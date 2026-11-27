/**
 * Web 层统一处理:响应形态、异常映射、链路 ID 与幂等。
 *
 * <p>约定都在这里落地:Long/long 一律序列化为字符串(雪花 ID 超出 JS 安全整数范围);
 * {@code GlobalExceptionHandler} 把异常映射为统一响应体,并为"模块已关闭""资源不存在"等场景留出解释扩展点;
 * {@code TraceIdFilter} 生成或透传链路 ID 并写入 MDC(日志与审计共用);{@code IdempotencyFilter}
 * 用 Redis 为创建类接口做 {@code Idempotency-Key} 去重。
 *
 * <p>依赖方向:依赖 security(登录主体)与 tenant(租户属性);被 audit、job、plugin、security 依赖。
 */
package com.shi.saas.framework.web;
