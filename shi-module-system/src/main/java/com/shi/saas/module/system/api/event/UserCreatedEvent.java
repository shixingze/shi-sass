package com.shi.saas.module.system.api.event;

/**
 * 用户创建完成事件,事务提交后触发。
 *
 * <p>典型用途:同步到外部通讯录、发送初始密码通知、给外部系统建账号映射。
 *
 * @param tenantId 租户 id
 * @param userId   用户 id
 * @param username 登录名
 * @param nickname 昵称
 * @param deptId   所属部门
 */
public record UserCreatedEvent(
        long tenantId,
        long userId,
        String username,
        String nickname,
        Long deptId) {
}
