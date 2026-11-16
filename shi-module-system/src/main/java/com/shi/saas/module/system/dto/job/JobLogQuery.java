package com.shi.saas.module.system.dto.job;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import java.time.Instant;

/** 执行日志查询。jobId 为空查看全部任务;status 0 运行中 1 成功 2 失败。 */
public record JobLogQuery(
        Long jobId,
        @Min(0) @Max(2) Integer status,
        Instant from,
        Instant to,
        @Min(1) Integer page,
        @Min(1) @Max(200) Integer size) {

    public JobLogQuery {
        page = page == null ? 1 : page;
        size = size == null ? 20 : size;
    }
}
