package com.shi.saas.module.system.dto.config;

import java.time.LocalDateTime;

/** 敏感参数(sensitive=1)的值始终以占位符返回,接口不提供明文读取。 */
public record ConfigResp(
        Long id,
        String configKey,
        String configValue,
        String name,
        Integer sensitive,
        String remark,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
