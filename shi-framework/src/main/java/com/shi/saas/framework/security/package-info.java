/**
 * 认证、会话与权限。
 *
 * <p>采用<b>服务端会话 + httpOnly Cookie</b>(不在浏览器里存 JWT),换来可即时吊销、可踢人;
 * 配套实现:CSRF 双提交 Cookie、登录限流与账号锁定、首次登录强制改密、
 * 权限版本号(角色/套餐变更后,在线用户下次请求自动重载,无需重新登录)。
 *
 * <p>当前身份由 {@code ShiPrincipal} 承载(预留委托身份字段),业务统一通过 {@code CurrentUser} 读取;
 * 权限判定统一走 {@code ShiPermissionService}({@code @ss.has(...)})。
 *
 * <p>依赖方向:依赖 mybatis(公共字段填充)、tenant(租户上下文)、tx(提交后副作用)、web(链路 ID);
 * 被 audit、dataclass、datascope、web 依赖。
 */
package com.shi.saas.framework.security;
