package com.shi.saas.module.system.dto.dept;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/** 修改部门。未出现(null)的字段保持不变。 */
public record DeptUpdateReq(
        @Size(min = 1, max = 64) String name,
        Integer sort,
        Long leaderId,
        @Min(0) @Max(1) Integer status) {
}
