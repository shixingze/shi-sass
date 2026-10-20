package com.shi.saas.framework.security;

import java.util.Set;

/**
 * 登录时加载用户的功能权限与数据权限。由系统模块基于角色/菜单/套餐实现;
 * 使用者可提供自己的 Bean 覆盖(例如接入外部权限中心)。
 */
public interface AuthorizationLoader {

    Snapshot load(long tenantId, long userId);

    record Snapshot(Set<String> permissions, DataScopeGrant dataScope) {
        public static final Snapshot EMPTY = new Snapshot(Set.of(), DataScopeGrant.NONE);
    }
}
