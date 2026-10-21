package com.shi.saas.module.system.policy;

import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.ShiException;
import com.shi.saas.framework.security.CurrentUser;

import java.util.List;

/**
 * 全局数据(字典、菜单、套餐)对所有租户可见,但只有平台租户能修改——
 * 否则任何一个租户的管理员都能改动其他租户正在使用的全局配置。
 * 租户、套餐、菜单的管理功能整体只对平台租户开放(读也一样:租户列表包含所有客户)。
 */
public final class PlatformGuard {

    /** 平台租户的固定 ID(迁移脚本里的种子数据)。 */
    public static final long PLATFORM_TENANT_ID = 1L;
    /** 平台内置套餐的固定 ID:包含全部菜单(随菜单增删自动维护),只能分配给平台租户。 */
    public static final long PLATFORM_PACKAGE_ID = 1L;

    /** 只属于平台运营的权限点前缀:任何普通租户的套餐都不能包含它们。 */
    private static final List<String> PLATFORM_ONLY_PREFIXES = List.of(
            "system:menu:", "system:tenant:", "system:tenant-package:", "system:security-check:", "system:job:");

    private PlatformGuard() {
    }

    public static void requirePlatformTenant() {
        requirePlatformTenant("全局数据只能由平台管理员修改");
    }

    public static void requirePlatformTenant(String message) {
        if (CurrentUser.require().tenantId() != PLATFORM_TENANT_ID) {
            throw new ShiException(CommonErrorCode.FORBIDDEN, message);
        }
    }

    public static boolean isPlatformOnly(String permission) {
        return permission != null && PLATFORM_ONLY_PREFIXES.stream().anyMatch(permission::startsWith);
    }
}
