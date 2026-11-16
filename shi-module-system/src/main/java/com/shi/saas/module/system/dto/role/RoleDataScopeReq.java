package com.shi.saas.module.system.dto.role;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** 设置数据范围:1 全部 2 本部门及以下 3 仅本部门 4 仅本人 5 自定义(此时 deptIds 必填)。 */
public record RoleDataScopeReq(
        @NotNull @Min(1) @Max(5) Integer dataScope,
        @Size(max = 500) List<Long> deptIds) {
}
