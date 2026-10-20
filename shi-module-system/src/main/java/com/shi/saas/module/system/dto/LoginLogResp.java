package com.shi.saas.module.system.dto;

import java.time.LocalDateTime;

/** 登录日志。时间为 UTC。 */
public record LoginLogResp(
        Long id,
        Long userId,
        String username,
        boolean success,
        String failReason,
        String clientIp,
        String userAgent,
        String traceId,
        LocalDateTime createdAt) {
}
