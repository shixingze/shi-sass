package com.shi.saas.module.system.dto.audit;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.time.Instant;

/**
 * 操作日志查询。username、module、action、bizId 为精确或前缀以外的"包含"匹配(已转义通配符);
 * success 为 true 只看成功,false 只看失败。from / to 是 ISO-8601 时刻(UTC,如 2026-10-19T00:00:00Z),闭开区间 [from, to)。
 */
public record AuditLogQuery(
        @Size(max = 64) String username,
        @Size(max = 64) String module,
        @Size(max = 128) String action,
        @Min(1) @Max(4) Integer opType,
        @Size(max = 64) String bizType,
        @Size(max = 64) String bizId,
        Boolean success,
        Instant from,
        Instant to,
        @Min(1) Integer page,
        @Min(1) @Max(200) Integer size) {

    public AuditLogQuery {
        page = page == null ? 1 : page;
        size = size == null ? 20 : size;
    }
}
