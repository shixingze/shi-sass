package com.shi.saas.module.system.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shi.saas.framework.audit.AuditEntry;
import com.shi.saas.framework.audit.AuditSink;
import com.shi.saas.framework.tenant.TenantContext;
import com.shi.saas.module.system.entity.SysAuditLog;
import com.shi.saas.module.system.mapper.SysAuditLogMapper;
import org.springframework.stereotype.Component;

/**
 * 把审计记录写入 sys_audit_log。使用独立的 ObjectMapper:审计 JSON 的格式不应随 Web 层的 Jackson 配置变化。
 * 在审计记录自己的租户下写入,与调用线程当前的租户上下文无关。
 */
@Component
public class AuditLogWriter implements AuditSink {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final SysAuditLogMapper mapper;

    public AuditLogWriter(SysAuditLogMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public void write(AuditEntry entry) {
        SysAuditLog row = new SysAuditLog();
        row.setActorType(entry.actorType());
        row.setUserId(entry.userId());
        row.setUsername(entry.username());
        row.setOnBehalfOf(entry.onBehalfOf());
        row.setModule(entry.module());
        row.setAction(entry.action());
        row.setOpType(entry.opType());
        row.setBizType(entry.bizType());
        row.setBizId(entry.bizId());
        row.setHttpMethod(entry.httpMethod());
        row.setRequestUri(entry.requestUri());
        row.setRequestParams(entry.requestParams() == null || entry.requestParams().isEmpty()
                ? null : toJson(entry.requestParams()));
        row.setChanges(entry.changes().isEmpty() ? null : toJson(entry.changes()));
        row.setContext(entry.context() == null || entry.context().isEmpty() ? null : truncate(toJson(entry.context()), 2000));
        row.setClientIp(entry.clientIp());
        row.setUserAgent(entry.userAgent());
        row.setTraceId(entry.traceId());
        row.setResultCode(entry.resultCode());
        row.setErrorMessage(entry.errorMessage());
        row.setDurationMs(entry.durationMs());
        TenantContext.runAs(entry.tenantId(), () -> {
            mapper.insert(row);
        });
    }

    private static String toJson(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("审计 JSON 序列化失败", e);
        }
    }

    /** 补充上下文是旁路信息,超出列容量时截断而不是让整条审计写入失败。 */
    private static String truncate(String json, int max) {
        return json.length() <= max ? json : json.substring(0, max - 1) + "…";
    }
}
