package com.shi.plugin.demo.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/** 示例业务分页查询。keyword 匹配名称或规格。 */
public record GadgetQuery(
        @Size(max = 100) String keyword,
        @Min(1) Integer page,
        @Min(1) @Max(200) Integer size) {

    public GadgetQuery {
        page = page == null ? 1 : page;
        size = size == null ? 20 : size;
    }
}
