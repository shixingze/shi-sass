package com.shi.saas.module.system.dto.job;

import java.time.LocalDateTime;

public record JobLogResp(
        Long id,
        Long jobId,
        String jobName,
        String handler,
        Integer triggerType,
        Integer status,
        LocalDateTime startedAt,
        LocalDateTime finishedAt,
        Integer durationMs,
        String message,
        String node,
        Long triggeredBy) {
}
