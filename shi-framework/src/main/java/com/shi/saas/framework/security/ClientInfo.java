package com.shi.saas.framework.security;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 客户端信息。IP 取 {@code getRemoteAddr()}:只有在反向代理可信时才应开启
 * {@code server.forward-headers-strategy},否则 X-Forwarded-For 可被客户端伪造,绕过按 IP 的限流。
 */
public record ClientInfo(String ip, String userAgent) {

    public static ClientInfo from(HttpServletRequest request) {
        String ua = request.getHeader("User-Agent");
        if (ua != null && ua.length() > 255) {
            ua = ua.substring(0, 255);
        }
        return new ClientInfo(request.getRemoteAddr(), ua);
    }
}
