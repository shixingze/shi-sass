package com.shi.saas.module.system.dto.role;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** 分配菜单:整体替换该角色的菜单集合。必须在租户套餐范围内,且不能超出操作者自己的权限。 */
public record RoleMenusReq(@NotNull @Size(max = 2000) List<Long> menuIds) {
}
