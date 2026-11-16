package com.shi.saas.module.system.dto.job;

import java.time.LocalDateTime;

/** nextRunAt 仅对启用的任务有值(UTC),是本节点按 cron 算出的下一次触发时间。 */
public record JobResp(
        Long id,
        String name,
        String handler,
        String params,
        String cronExpression,
        Integer status,
        Integer lockAtMostSeconds,
        Integer builtin,
        String remark,
        LocalDateTime lastRunAt,
        Integer lastStatus,
        Integer lastDurationMs,
        LocalDateTime nextRunAt,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
