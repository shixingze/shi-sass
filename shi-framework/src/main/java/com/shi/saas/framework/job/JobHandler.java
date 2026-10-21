package com.shi.saas.framework.job;

/**
 * 可被"定时任务管理"调度的处理器。把实现类声明为 Spring Bean 即自动注册,无需其他配置。
 * <p>安全约定:界面和数据库里的任务只能<b>按名字引用</b>已注册的处理器,
 * 不能填写任意类名或方法——否则任务管理就成了远程代码执行入口。
 * <p>处理器运行在调度线程里,<b>没有租户上下文</b>:访问租户表必须自己用
 * {@code TenantContext.runAs(tenantId, ...)} 显式指定;任务抛出的异常会被记录为本次执行失败,不影响下一次调度。
 */
public interface JobHandler {

    /** 处理器名称,全局唯一,建议 {@code 模块.动作},如 {@code tenant.expiry-sweep}。 */
    String name();

    /** 给管理员看的说明。 */
    String description();

    /** 任务保存时校验参数;不合法抛 {@link IllegalArgumentException}(消息会原样返回给管理员)。默认接受任何参数。 */
    default void validateParams(String params) {
    }

    void execute(JobContext context);
}
