package com.shi.saas.framework.security;

import com.shi.saas.common.api.CommonErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;

/**
 * 权限即时生效:比对会话里的权限版本与 Redis 中的当前版本,不一致就重载权限并写回会话,本次请求即按新权限鉴权。
 * 重载时发现账号已停用或删除,则直接结束会话并返回 401。重载发生时响应头带 {@code X-Permission-Refreshed: true},
 * 前端据此重新拉取菜单与按钮权限。
 * <p>必须放在 {@link TenantContextFilter} 之后(重载要查租户表),并在 {@link PasswordChangeRequiredFilter} 之前。
 */
@Slf4j
public class PermissionVersionFilter extends OncePerRequestFilter {

    public static final String REFRESHED_HEADER = "X-Permission-Refreshed";

    private final PermissionVersionService versions;
    private final PrincipalRefresher refresher;
    private final SessionLoginSupport sessionSupport;
    private final SecurityResponses responses;

    public PermissionVersionFilter(PermissionVersionService versions, PrincipalRefresher refresher,
                                   SessionLoginSupport sessionSupport, SecurityResponses responses) {
        this.versions = versions;
        this.refresher = refresher;
        this.sessionSupport = sessionSupport;
        this.responses = responses;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        ShiPrincipal principal = CurrentUser.principal().orElse(null);
        if (principal == null || principal.actorType() != ActorType.USER || principal.permVersion() == null) {
            chain.doFilter(request, response);
            return;
        }

        // 先读版本再加载:加载期间发生的变更会让下一次请求再次重载
        String latest = versions.current(principal.tenantId(), principal.userId());
        if (latest.equals(principal.permVersion())) {
            chain.doFilter(request, response);
            return;
        }

        Optional<ShiPrincipal> refreshed = refresher.refresh(principal);
        if (refreshed.isEmpty()) {
            log.info("权限重载时发现账号不可用,结束会话: {}", principal.getName());
            endSession(request);
            responses.write(response, HttpServletResponse.SC_UNAUTHORIZED, CommonErrorCode.UNAUTHORIZED);
            return;
        }
        sessionSupport.update(refreshed.get().withPermVersion(latest), request, response);
        response.setHeader(REFRESHED_HEADER, "true");
        chain.doFilter(request, response);
    }

    private static void endSession(HttpServletRequest request) {
        SecurityContextHolder.clearContext();
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
    }
}
