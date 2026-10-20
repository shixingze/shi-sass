package com.shi.saas.framework.security;

import com.shi.saas.framework.tenant.TenantContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 租户上下文的唯一来源:已认证的 {@link ShiPrincipal}。
 * 请求头、参数、请求体里的任何租户字段都不会被采信(架构文档第 5.1 节)。
 */
public class TenantContextFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            CurrentUser.principal().ifPresent(p -> {
                TenantContext.set(p.tenantId());
                MDC.put("tenantId", String.valueOf(p.tenantId()));
                MDC.put("userId", String.valueOf(p.userId()));
            });
            chain.doFilter(request, response);
        } finally {
            TenantContext.clear();
            MDC.remove("tenantId");
            MDC.remove("userId");
        }
    }
}
