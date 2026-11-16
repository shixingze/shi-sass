package com.shi.saas.module.system.dto.job;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 新增任务。handler 必须是已注册的处理器名称,创建后不可修改。 */
public record JobCreateReq(
        @NotBlank @Size(max = 100) String name,
        @NotBlank @Size(max = 100) String handler,
        @Size(max = 1000) String params,
        @NotBlank @Size(max = 64) String cronExpression,
        @Min(10) @Max(3600) Integer lockAtMostSeconds,
        @Size(max = 255) String remark) {
}
