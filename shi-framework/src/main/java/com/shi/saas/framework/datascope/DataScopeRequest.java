package com.shi.saas.framework.datascope;

import com.shi.saas.framework.security.DataScopeGrant;

/**
 * 自定义数据范围扩展点的入参。只暴露做判断必需的事实,不暴露 Mapper 或 Entity。
 *
 * @param tenantId    当前租户
 * @param userId      当前用户
 * @param deptId      当前用户所属部门,可能为空
 * @param grant       角色算出来的数据范围(类型集合 + 自定义部门集合)
 * @param table       正在被加条件的表名
 * @param alias       该表在 SQL 里的别名,可能为空
 * @param statementId MyBatis 语句 ID(接口全名 + 方法名)
 */
public record DataScopeRequest(
        long tenantId,
        long userId,
        Long deptId,
        DataScopeGrant grant,
        String table,
        String alias,
        String statementId) {

    /** 把列名按当前 SQL 的别名限定好,例如 {@code dept_id} → {@code u.dept_id}。 */
    public String column(String name) {
        return alias == null || alias.isBlank() ? name : alias + "." + name;
    }
}
