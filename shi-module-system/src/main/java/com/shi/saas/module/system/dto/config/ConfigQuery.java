package com.shi.saas.module.system.dto.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/** 参数列表查询。keyword 匹配键或名称。 */
public record ConfigQuery(
        @Size(max = 128) String keyword,
        @Min(1) Integer page,
        @Min(1) @Max(200) Integer size) {

    public ConfigQuery {
        page = page == null ? 1 : page;
        size = size == null ? 20 : size;
    }
}
