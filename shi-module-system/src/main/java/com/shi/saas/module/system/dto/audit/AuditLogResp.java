package com.shi.saas.module.system.dto.audit;

import com.fasterxml.jackson.databind.JsonNode;
import com.shi.saas.framework.audit.FieldChange;

import java.time.LocalDateTime;
import java.util.List;

/** 操作日志。changes 中 RESTRICTED 字段没有 old / new,CONFIDENTIAL 字段是脱敏值。时间为 UTC。 */
public record AuditLogResp(
        Long id,
        Integer actorType,
        Long userId,
        String username,
        Long onBehalfOf,
        String module,
        String action,
        Integer opType,
        String bizType,
        String bizId,
        String httpMethod,
        String requestUri,
        JsonNode requestParams,
        List<FieldChange> changes,
        String clientIp,
        String userAgent,
        String traceId,
        Integer resultCode,
        String errorMessage,
        Integer durationMs,
        LocalDateTime createdAt) {
}
