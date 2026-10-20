package com.shi.saas.test;

import com.shi.saas.framework.security.DataScopeGrant;
import com.shi.saas.framework.security.ShiPrincipal;
import jakarta.servlet.http.Cookie;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;
import java.util.Set;

/**
 * MockMvc 测试里"以某租户、某权限登录"的辅助方法:直接注入已认证的 {@link ShiPrincipal},
 * 并带上一对匹配的 CSRF Cookie / 请求头,不经过登录流程(登录流程本身由真实 HTTP 的测试覆盖)。
 *
 * <p><b>不要使用 Spring Security 自带的 {@code csrf()} 后处理器</b>:它会把过滤器链里共享的
 * CsrfTokenRepository 整体替换为基于 Session 的实现,导致同一个 Spring 上下文里之后发起的真实 HTTP 请求
 * 全部因 CSRF 校验失败而被拒绝。这里改为手工带上 Cookie + 请求头,不修改任何全局状态。
 */
public final class ShiTestSecurity {

    private static final String CSRF_VALUE = "test-csrf-token-for-mockmvc";

    private ShiTestSecurity() {
    }

    /** 只附带有效 CSRF(不登录),用于验证"已通过 CSRF 但未认证 → 401"。 */
    public static RequestPostProcessor withCsrf() {
        return request -> {
            request.setCookies(new Cookie("XSRF-TOKEN", CSRF_VALUE));
            request.addHeader("X-XSRF-TOKEN", CSRF_VALUE);
            return request;
        };
    }

    /** 拥有"全部数据"范围的测试用户。 */
    public static RequestPostProcessor asTenant(long tenantId, String... permissions) {
        return asUser(tenantId, 1L, null, new DataScopeGrant(Set.of(DataScopeGrant.ALL), Set.of()), permissions);
    }

    public static RequestPostProcessor asUser(long tenantId, long userId, Long deptId, DataScopeGrant dataScope,
                                              String... permissions) {
        return request -> {
            ShiPrincipal principal = ShiPrincipal.ofUser(tenantId, userId, "test-user-" + userId, "Test", deptId,
                    false, Set.of(permissions), dataScope);
            Authentication authentication = UsernamePasswordAuthenticationToken.authenticated(
                    principal, null, List.of(new SimpleGrantedAuthority("ROLE_USER")));
            RequestPostProcessor auth = SecurityMockMvcRequestPostProcessors.authentication(authentication);
            return withCsrf().postProcessRequest(auth.postProcessRequest(request));
        };
    }
}
