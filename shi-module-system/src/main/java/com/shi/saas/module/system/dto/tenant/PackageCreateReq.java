package com.shi.saas.module.system.dto.tenant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** 新增套餐。菜单必须是启用的,且不能包含平台专属功能(菜单、租户、套餐、安全体检)。 */
public record PackageCreateReq(
        @NotBlank @Size(max = 64) String name,
        @Size(max = 255) String remark,
        @NotNull @Size(max = 2000) List<Long> menuIds) {
}
