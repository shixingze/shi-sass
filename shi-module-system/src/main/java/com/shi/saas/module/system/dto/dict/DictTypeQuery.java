package com.shi.saas.module.system.dto.dict;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/** 字典类型查询。keyword 匹配编码或名称。 */
public record DictTypeQuery(
        @Size(max = 100) String keyword,
        @Min(1) Integer page,
        @Min(1) @Max(200) Integer size) {

    public DictTypeQuery {
        page = page == null ? 1 : page;
        size = size == null ? 20 : size;
    }
}
