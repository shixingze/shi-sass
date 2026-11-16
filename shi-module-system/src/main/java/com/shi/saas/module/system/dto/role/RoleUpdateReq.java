package com.shi.saas.module.system.dto.role;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/** 修改角色。编码不可修改;null 表示不修改。内置角色不能停用。 */
public record RoleUpdateReq(
        @Size(min = 1, max = 64) String name,
        Integer sort,
        @Min(0) @Max(1) Integer status,
        @Size(max = 255) String remark) {
}
