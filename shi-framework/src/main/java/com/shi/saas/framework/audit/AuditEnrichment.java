package com.shi.saas.framework.audit;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 审计补充上下文的载体,交给 {@link AuditEnricher} 填充。
 * <p>写入的键值会作为 JSON 存进 {@code sys_audit_log.context},不参与检索,只用于事后解释"当时是什么情况"。
 * 故意设上限:审计是旁路,任何补充内容都不允许影响业务或撑爆一行记录。
 */
public final class AuditEnrichment {

    /** 单条审计最多接受 20 个补充键,超出部分静默丢弃。 */
    private static final int MAX_KEYS = 20;

    private final String module;
    private final String action;
    private final String bizType;
    private final String bizId;
    private final Map<String, Object> attributes = new LinkedHashMap<>();

    public AuditEnrichment(String module, String action, String bizType, String bizId) {
        this.module = module;
        this.action = action;
        this.bizType = bizType;
        this.bizId = bizId;
    }

    public String module() {
        return module;
    }

    public String action() {
        return action;
    }

    public String bizType() {
        return bizType;
    }

    public String bizId() {
        return bizId;
    }

    /**
     * 补充一个上下文项。键为空、值 null 或已达上限时忽略——补充上下文失败不应中断审计。
     *
     * @return this,便于链式调用
     */
    public AuditEnrichment put(String key, Object value) {
        if (key == null || key.isBlank() || value == null || attributes.size() >= MAX_KEYS) {
            return this;
        }
        attributes.put(key.length() > 64 ? key.substring(0, 64) : key, value);
        return this;
    }

    public Map<String, Object> attributes() {
        return Collections.unmodifiableMap(attributes);
    }
}
