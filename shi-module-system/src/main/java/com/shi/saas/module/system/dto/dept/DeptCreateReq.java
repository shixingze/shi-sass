package com.shi.saas.module.system.dto.dept;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** 新增部门。parentId=0 表示顶级部门。 */
public record DeptCreateReq(
        @NotNull @PositiveOrZero Long parentId,
        @NotBlank @Size(max = 64) String name,
        Integer sort,
        Long leaderId) {
}
