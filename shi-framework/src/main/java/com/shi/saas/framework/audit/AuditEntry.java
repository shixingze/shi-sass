package com.shi.saas.framework.audit;

import lombok.Builder;

import java.util.List;
import java.util.Map;

/**
 * 一条待写入的审计记录。
 *
 * <p>字段多且大部分可选,统一用 {@link #builder()} 构造:21 个位置参数直接 new 出来,
 * 阅读时数不出"第 9 个到底是 bizType 还是 bizId"。
 */
@Builder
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
