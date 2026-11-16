package com.shi.saas.module.system.dto.role;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/** 角色列表查询。keyword 匹配名称或编码。 */
public record RoleQuery(
        @Size(max = 64) String keyword,
        @Min(0) @Max(1) Integer status,
        @Min(1) Integer page,
        @Min(1) @Max(200) Integer size) {

    public RoleQuery {
        page = page == null ? 1 : page;
        size = size == null ? 20 : size;
    }
}
