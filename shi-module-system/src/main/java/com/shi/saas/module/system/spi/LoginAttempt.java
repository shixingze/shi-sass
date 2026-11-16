package com.shi.saas.module.system.spi;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 一次登录尝试的原始输入,交给 {@link LoginAuthenticator}。
 *
 * @param tenantId   已经解析并校验过可用性的租户 id
 * @param tenantCode 租户编码(登录页填的那个)
 * @param username   请求里的用户名
 * @param password   请求里的 password 字段。用于验证码 / 一次性票据 / 客户端断言等非密码凭证时,
 *                   这里放的就是那串凭证;真实密码场景下它才是密码
 * @param request    原始请求,SSO 回跳、取 Header、取 Cookie 都从这里拿
 */
public record LoginAttempt(
        long tenantId,
        String tenantCode,
        String username,
        String password,
        HttpServletRequest request) {
}
