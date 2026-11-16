package com.shi.saas.module.system.dto.job;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/** 修改任务。字段为 null 表示不修改(params 传空串表示清空);处理器不可修改。 */
public record JobUpdateReq(
        @Size(max = 100) String name,
        @Size(max = 1000) String params,
        @Size(max = 64) String cronExpression,
        @Min(10) @Max(3600) Integer lockAtMostSeconds,
        @Size(max = 255) String remark) {
}
