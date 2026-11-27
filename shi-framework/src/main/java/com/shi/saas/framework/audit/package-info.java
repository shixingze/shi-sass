/**
 * 审计与字段级变更历史。
 *
 * <p>{@code @AuditLog} 标注写接口,{@code AuditInterceptor} 的位置在方法级鉴权<b>之外</b>:
 * 被拒绝(403)、校验失败、业务异常的调用同样留痕,并带上结果码。字段级变更由业务代码通过
 * {@code AuditContext} 提供;失败调用不记录变更(事务已回滚,改动并未生效)。
 *
 * <p>记录经 {@code AuditSink} 落库,数据库触发器保证只追加、不可修改;{@code AuditEnricher}
 * 可在写入前补充业务上下文(补充失败只记日志,不影响业务与审计本身)。
 *
 * <p>依赖方向:依赖 dataclass(敏感字段与脱敏)、security(操作者身份)、tenant、web(链路 ID);
 * 不被其他 framework 包依赖。
 */
package com.shi.saas.framework.audit;
