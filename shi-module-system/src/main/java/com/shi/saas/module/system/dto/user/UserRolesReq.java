package com.shi.saas.module.system.dto.user;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** 分配角色:整体替换该用户的角色集合(空列表表示移除全部角色)。 */
public record UserRolesReq(@NotNull @Size(max = 50) List<Long> roleIds) {
}
