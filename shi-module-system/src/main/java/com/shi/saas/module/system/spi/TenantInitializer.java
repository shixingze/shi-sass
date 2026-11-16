package com.shi.saas.module.system.spi;

import com.shi.saas.module.system.api.event.TenantCreatedEvent;

/**
 * 租户开通时的初始化扩展点(架构文档 4.3)。
 *
 * <p>典型用途:给新租户建业务侧的基础数据(默认仓库、默认审批流程、示例项目、初始化字典)。
 *
 * <p>执行时机与事务语义:
 * <ul>
 *   <li>在"租户 + 根部门 + 内置角色 + 初始管理员"建好之后、<b>同一个事务内</b>执行;</li>
 *   <li>已经处于该租户的上下文中,访问带 {@code tenant_id} 的表会自动带上租户条件;</li>
 *   <li>抛异常 → 整个租户创建回滚(不留半个租户)。这是刻意的:初始化失败却留下空租户,
 *       运维很难发现;宁可让平台管理员看到失败原因重试。确实允许失败的场景请自己 try/catch 并记日志。</li>
 * </ul>
 */
@FunctionalInterface
public interface TenantInitializer {

    /** 初始化一个刚创建好的租户。 */
    void initialize(TenantCreatedEvent tenant);
}
