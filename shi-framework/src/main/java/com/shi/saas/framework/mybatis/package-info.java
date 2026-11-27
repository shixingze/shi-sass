/**
 * MyBatis-Plus 的公共装配:实体基类、公共字段填充与拦截器顺序。
 *
 * <p>{@code BaseEntity} / {@code TenantBaseEntity} 统一提供主键、审计字段、逻辑删除与乐观锁列,
 * {@code AppendOnlyEntity} 供只追加的日志表使用(禁止更新与删除)。
 * {@code ShiMetaObjectHandler} 在插入/更新时自动填充公共字段,并对租户表<b>强制写入当前租户</b>,
 * 覆盖任何外部传入值。
 *
 * <p>拦截器顺序固定为:多租户 → 数据权限 → 分页 → 乐观锁 → 防全表更新/删除。顺序错了会漏隔离或误伤分页。
 *
 * <p>依赖方向:依赖 datascope(数据权限处理器)与 tenant(租户拦截);被 security 依赖。
 */
package com.shi.saas.framework.mybatis;
