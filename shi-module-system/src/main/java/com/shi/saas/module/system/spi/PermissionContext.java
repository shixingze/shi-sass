package com.shi.saas.module.system.spi;

import java.util.Set;

/**
 * 权限计算上下文(只读)。
 *
 * @param tenantId 当前租户
 * @param userId   当前用户
 * @param granted  核心已经算出来的权限点(角色菜单 ∩ 套餐菜单)
 */
public record PermissionContext(long tenantId, long userId, Set<String> granted) {
}
