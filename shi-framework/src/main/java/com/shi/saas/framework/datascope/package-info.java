/**
 * 数据权限:在租户隔离之上,再按角色的数据范围收窄查询。
 *
 * <p>Mapper 方法标注 {@code @DataScope(table = "sys_user")},由 MyBatis-Plus 的
 * DataPermissionInterceptor 调用 {@code ShiDataPermissionHandler} 追加条件。
 * 必须指明被过滤的表:一条 SQL 里可能有多张表,只有指定的表会被加条件,避免误伤关联表。
 *
 * <p>五种范围(全部 / 本部门及以下 / 本部门 / 仅本人 / 自定义部门)由 {@code DataScopeProvider} 计算,
 * 业务可注册自己的实现追加规则;确需跳过时用 {@code @DataScopeBypass}(会写审计说明原因)。
 *
 * <p>依赖方向:依赖 security(当前用户)与 tenant;被 mybatis 依赖。
 */
package com.shi.saas.framework.datascope;
