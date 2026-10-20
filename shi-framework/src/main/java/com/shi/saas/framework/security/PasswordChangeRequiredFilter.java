package com.shi.saas.framework.security;

import com.shi.saas.common.api.CommonErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Set;

/**
 * 首次登录/密码被重置后({@code mustChangePassword}),在改密之前只允许访问少数几个接口,
 * 其余一律 403 + 错误码 2005。这是服务端强制,不依赖前端跳转。
 */
public class PasswordChangeRequiredFilter extends OncePerRequestFilter {

    private static final Set<String> ALLOWED = Set.of(
            "/api/v1/auth/me",
            "/api/v1/auth/password",
            "/api/v1/auth/logout",
            "/api/v1/auth/csrf");

    private final SecurityResponses responses;

    public PasswordChangeRequiredFilter(SecurityResponses responses) {
        this.responses = responses;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        boolean blocked = CurrentUser.principal()
                .map(ShiPrincipal::mustChangePassword)
                .orElse(false)
                && !ALLOWED.contains(pathWithinContext(request));
        if (blocked) {
            responses.write(response, HttpServletResponse.SC_FORBIDDEN, CommonErrorCode.PASSWORD_CHANGE_REQUIRED);
            return;
        }
        chain.doFilter(request, response);
    }

    private static String pathWithinContext(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String context = request.getContextPath();
        return context != null && !context.isEmpty() && uri.startsWith(context) ? uri.substring(context.length()) : uri;
    }
}
