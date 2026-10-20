package com.shi.saas.framework.security;

import java.io.Serializable;
import java.util.Set;

/**
 * 用户的数据权限汇总(多个角色取并集)。
 * <p>types 取值同 sys_role.data_scope:1 全部、2 本部门及以下、3 仅本部门、4 仅本人、5 自定义部门。
 */
public record DataScopeGrant(Set<Integer> types, Set<Long> customDeptIds) implements Serializable {

    public static final int ALL = 1;
    public static final int DEPT_AND_CHILDREN = 2;
    public static final int DEPT_ONLY = 3;
    public static final int SELF_ONLY = 4;
    public static final int CUSTOM = 5;

    public static final DataScopeGrant NONE = new DataScopeGrant(Set.of(), Set.of());

    public DataScopeGrant {
        types = Set.copyOf(types);
        customDeptIds = Set.copyOf(customDeptIds);
    }

    public boolean all() {
        return types.contains(ALL);
    }
}
