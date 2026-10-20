package com.shi.saas.framework.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * 登录态的建立、刷新、注销,以及按用户淘汰/踢出会话。
 * <p>自定义登录接口(而不是 formLogin)需要自己完成 Spring Security 登录后的三件事:
 * 防会话固定(换 Session ID)、CSRF 令牌轮换、显式保存 SecurityContext。这里集中做,业务代码不要绕过。
 */
@Slf4j
public class SessionLoginSupport {

    private final SecurityContextRepository contextRepository = new HttpSessionSecurityContextRepository();
    private final SessionAuthenticationStrategy sessionStrategy;
    private final LogoutHandler logoutHandler;
    private final CsrfTokenRepository csrfTokenRepository;
    private final FindByIndexNameSessionRepository<? extends Session> sessions;
    private final int maxPerUser;

    public SessionLoginSupport(SessionAuthenticationStrategy sessionStrategy,
                               LogoutHandler logoutHandler,
                               CsrfTokenRepository csrfTokenRepository,
                               FindByIndexNameSessionRepository<? extends Session> sessions,
                               int maxPerUser) {
        this.sessionStrategy = sessionStrategy;
        this.logoutHandler = logoutHandler;
        this.csrfTokenRepository = csrfTokenRepository;
        this.sessions = sessions;
        this.maxPerUser = Math.max(1, maxPerUser);
    }

    /** 认证成功后建立登录态。 */
    public void establish(ShiPrincipal principal, HttpServletRequest request, HttpServletResponse response) {
        // 先给新会话腾位置(新会话此时还没有写入索引)
        evictOldest(principal.getName(), maxPerUser - 1);

        Authentication authentication = toAuthentication(principal);
        // 换 Session ID(防会话固定)
        sessionStrategy.onAuthentication(authentication, request, response);
        persist(authentication, request, response);
        rotateCsrfToken(request, response);
    }

    /** 主体信息变化(如改密后清除 mustChangePassword)后刷新当前会话,并换 Session ID 与 CSRF 令牌。 */
    public void refresh(ShiPrincipal principal, HttpServletRequest request, HttpServletResponse response) {
        Authentication authentication = toAuthentication(principal);
        if (request.getSession(false) != null) {
            request.changeSessionId();
        }
        persist(authentication, request, response);
        rotateCsrfToken(request, response);
    }

    /**
     * 只更新会话里的主体(权限重载时使用):不换 Session ID、不轮换 CSRF 令牌,
     * 因为这不是登录态的变化,而是同一个登录态下授权内容的变化。
     */
    public void update(ShiPrincipal principal, HttpServletRequest request, HttpServletResponse response) {
        persist(toAuthentication(principal), request, response);
    }

    /**
     * 立即生成并写出新的 CSRF 令牌。
     * <p>不能依赖 Spring Security 的 CsrfAuthenticationStrategy:它只清掉旧 Cookie,新令牌是"延迟生成"的,
     * 登录响应里不会带上新 Cookie,导致前端登录后的第一个写请求缺少令牌而被拒绝(M1 测试中发现的缺陷)。
     */
    private void rotateCsrfToken(HttpServletRequest request, HttpServletResponse response) {
        csrfTokenRepository.saveToken(csrfTokenRepository.generateToken(request), request, response);
    }

    public void logout(HttpServletRequest request, HttpServletResponse response) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        logoutHandler.logout(request, response, authentication);
    }

    /** 踢出该用户的全部会话(管理员强制下线、停用账号时使用)。 */
    public int kickAll(long tenantId, long userId) {
        return kickExcept(ShiPrincipal.nameOf(tenantId, userId), null);
    }

    /** 踢出该用户除当前会话外的其他会话(改密后使用)。 */
    public int kickOthers(ShiPrincipal principal, String currentSessionId) {
        return kickExcept(principal.getName(), currentSessionId);
    }

    private int kickExcept(String principalName, String keepSessionId) {
        Map<String, ? extends Session> found = sessions.findByPrincipalName(principalName);
        int count = 0;
        for (String id : found.keySet()) {
            if (!id.equals(keepSessionId)) {
                sessions.deleteById(id);
                count++;
            }
        }
        return count;
    }

    private void evictOldest(String principalName, int keep) {
        Map<String, ? extends Session> found = sessions.findByPrincipalName(principalName);
        int excess = found.size() - Math.max(0, keep);
        if (excess <= 0) {
            return;
        }
        List<String> oldestFirst = found.entrySet().stream()
                .sorted(Comparator.comparing(e -> e.getValue().getCreationTime()))
                .map(Map.Entry::getKey)
                .toList();
        for (int i = 0; i < excess; i++) {
            sessions.deleteById(oldestFirst.get(i));
        }
        log.info("会话数超过上限,已淘汰 {} 个最旧会话: {}", excess, principalName);
    }

    private void persist(Authentication authentication, HttpServletRequest request, HttpServletResponse response) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        contextRepository.saveContext(context, request, response);
    }

    private static Authentication toAuthentication(ShiPrincipal principal) {
        return UsernamePasswordAuthenticationToken.authenticated(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_USER")));
    }
}
