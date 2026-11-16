package com.shi.saas.module.system.dto.tenant;

/** 租户的内置管理员(持有内置 tenant_admin 角色的账号)。status:0 启用 1 停用。 */
public record TenantAdminResp(Long userId, String username, String nickname, Integer status) {
}
