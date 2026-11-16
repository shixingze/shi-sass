package com.shi.saas.module.system.dto.job;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/** 任务列表查询。keyword 匹配任务名称或处理器名称。 */
public record JobQuery(
        @Size(max = 100) String keyword,
        @Min(0) @Max(1) Integer status,
        @Min(1) Integer page,
        @Min(1) @Max(200) Integer size) {

    public JobQuery {
        page = page == null ? 1 : page;
        size = size == null ? 20 : size;
    }
}
