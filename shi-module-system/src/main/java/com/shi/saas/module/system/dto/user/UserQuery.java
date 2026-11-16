package com.shi.saas.module.system.dto.user;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/** 用户列表查询。deptId 包含其所有下级部门。page 从 1 开始。 */
public record UserQuery(
        @Size(max = 64) String keyword,
        Long deptId,
        @Min(0) @Max(1) Integer status,
        @Min(1) Integer page,
        @Min(1) @Max(200) Integer size) {

    public UserQuery {
        page = page == null ? 1 : page;
        size = size == null ? 20 : size;
    }
}
