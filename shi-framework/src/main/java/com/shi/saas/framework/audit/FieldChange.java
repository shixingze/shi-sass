package com.shi.saas.framework.audit;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.shi.saas.framework.dataclass.Level;

/**
 * 一个字段的变更。RESTRICTED 级别的 old / new 恒为 null:这类字段只记录"已变更"。
 * CONFIDENTIAL 级别记录的是脱敏后的值。
 */
public record FieldChange(
        @JsonProperty("field") String field,
        @JsonProperty("label") String label,
        @JsonProperty("old") Object oldValue,
        @JsonProperty("new") Object newValue,
        @JsonProperty("level") Level level) {

    /** 用于没有实体可比对、但需要留痕的敏感变更(例如重置密码)。 */
    public static FieldChange restricted(String field, String label) {
        return new FieldChange(field, label, null, null, Level.RESTRICTED);
    }
}
