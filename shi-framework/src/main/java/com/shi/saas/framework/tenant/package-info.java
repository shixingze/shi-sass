/**
 * 租户上下文与 SQL 租户隔离,是整条链路的底座。
 *
 * <p>{@code TenantContext} 用 ThreadLocal 保存当前租户:租户只能来自已认证的 Principal 或显式的
 * {@code runAs},<b>不接受请求参数</b>;访问租户表而上下文为空时直接抛异常(fail closed),不会退化成"查全部"。
 * {@code ShiTenantLineHandler} 把租户条件注入 MyBatis-Plus 生成的 SQL,业务代码不手写 {@code tenant_id = ?};
 * 少数全局表在 {@code TenantProperties} 的忽略清单里。
 *
 * <p>依赖方向:本包<b>不依赖</b>其他 framework 包;被 audit、datascope、job、mybatis、security、web 依赖。
 */
package com.shi.saas.framework.tenant;
