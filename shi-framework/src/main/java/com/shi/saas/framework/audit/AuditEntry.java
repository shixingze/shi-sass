package com.shi.saas.framework.audit;

import java.util.List;
import java.util.Map;

/** 一条待写入的审计记录。 */
public record AuditEntry(
        long tenantId,
        int actorType,
        Long userId,
        String username,
        Long onBehalfOf,
        String module,
        String action,
        int opType,
        String bizType,
        String bizId,
        String httpMethod,
        String requestUri,
        Map<String, Object> requestParams,
        List<FieldChange> changes,
        String clientIp,
        String userAgent,
        String traceId,
        int resultCode,
        String errorMessage,
        int durationMs,
        /** 由 {@link AuditEnricher} 补充的上下文;没有补充时为空 Map。 */
        Map<String, Object> context) {
}
