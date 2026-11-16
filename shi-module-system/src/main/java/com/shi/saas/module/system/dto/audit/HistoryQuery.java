package com.shi.saas.module.system.dto.audit;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 某个业务对象的变更历史查询(详情页「变更历史」抽屉用)。 */
public record HistoryQuery(
        @NotBlank @Size(max = 64) String bizType,
        @NotBlank @Size(max = 64) String bizId,
        @Min(1) Integer page,
        @Min(1) @Max(200) Integer size) {

    public HistoryQuery {
        page = page == null ? 1 : page;
        size = size == null ? 20 : size;
    }
}
