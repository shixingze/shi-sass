package com.shi.saas.module.system.api.event;

/**
 * 租户创建完成。同一个类型有两个用途:
 * <ul>
 *   <li>交给 {@link com.shi.saas.module.system.spi.TenantInitializer}:租户、根部门、内置角色、初始管理员
 *       都已写入,<b>同一事务内</b>同步调用,初始化失败则整个租户回滚;</li>
 *   <li>作为领域事件发布:事务<b>提交之后</b>才触发({@code @TransactionalEventListener(phase = AFTER_COMMIT)});
 *       用普通 {@code @EventListener} 也能收到,但那时事务还没提交,读库可能读不到新租户。
 *       监听器抛异常不会影响已经提交的租户创建,只会记录日志。</li>
 * </ul>
 *
 * <p>只暴露标识与名称,不暴露租户实体,避免扩展方顺着实体去改核心字段
 * (改套餐、改到期时间都应该走管理接口,那样才有审计)。
 *
 * @param tenantId      租户 id
 * @param code          租户编码
 * @param name          租户名称
 * @param packageId     套餐 id
 * @param adminUsername 初始管理员登录名(扩展方要给人发通知时用得上)
 * @param rootDeptId    已建好的根部门 id(业务数据一般挂在它下面)
 */
public record TenantCreatedEvent(
        long tenantId,
        String code,
        String name,
        long packageId,
        String adminUsername,
        long rootDeptId) {
}
