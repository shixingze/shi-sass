package com.shi.saas.framework.audit;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标注在 Controller 方法上,记录一次操作的审计日志:谁、在何时、从哪里、对什么、结果如何。
 * <p>切面位于方法级鉴权之外,所以被拒绝(403)、校验失败、业务异常的调用也会留下记录(带结果码)。
 * 字段级变更由业务代码在更新前后调用 {@link AuditContext#changes} 提供;失败的调用不记录变更(事务已回滚)。
 * <p>不记录请求体与响应体(可能含密码、一次性口令);请求参数只记录查询串,且敏感参数名会被屏蔽。
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface AuditLog {

    String module();

    String action();

    OpType type() default OpType.OTHER;

    /** 业务对象类型,例如 "user"。 */
    String bizType() default "";

    /**
     * 业务对象 ID 的 SpEL 表达式。可引用方法参数(如 {@code #id})与返回值 {@code #result}
     * (如 {@code #result.data.id};失败时 result 为 null,请用 {@code ?.})。表达式求值失败按"无 ID"处理。
     */
    String bizId() default "";
}
