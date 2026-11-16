package com.shi.saas.module.system.dto.role;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 新增角色(自定义类型)。菜单授权、数据范围有各自的接口(权限点不同),
 * 新角色默认没有任何菜单、数据范围为"仅本人"(最小权限)。
 */
public record RoleCreateReq(
        @NotBlank @Size(max = 64) @Pattern(regexp = "^[A-Za-z][A-Za-z0-9_]*$", message = "编码以字母开头,只能包含字母、数字和下划线") String code,
        @NotBlank @Size(max = 64) String name,
        Integer sort,
        @Size(max = 255) String remark) {
}
