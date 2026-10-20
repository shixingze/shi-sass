package com.shi.saas.module.system.service;

import com.shi.saas.framework.security.ClientInfo;
import com.shi.saas.framework.tenant.TenantContext;
import com.shi.saas.framework.web.TraceIdFilter;
import com.shi.saas.module.system.entity.SysLoginLog;
import com.shi.saas.module.system.mapper.SysLoginLogMapper;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;

/** 登录日志:成功/失败都写。写日志失败只记录错误,不能影响登录流程本身。 */
@Slf4j
@Service
public class LoginLogService {

    private final SysLoginLogMapper mapper;

    public LoginLogService(SysLoginLogMapper mapper) {
        this.mapper = mapper;
    }

    /** @param tenantId 租户无法解析时传 0 */
    public void record(long tenantId, Long userId, String username, boolean success, String reason, ClientInfo client) {
        try {
            SysLoginLog entry = new SysLoginLog();
            entry.setUserId(userId);
            entry.setUsername(truncate(username, 64));
            entry.setSuccess(success ? 1 : 0);
            entry.setFailReason(success ? null : reason);
            entry.setClientIp(truncate(client.ip(), 45));
            entry.setUserAgent(truncate(client.userAgent(), 255));
            entry.setTraceId(truncate(MDC.get(TraceIdFilter.MDC_KEY), 64));
            TenantContext.runAs(tenantId, () -> {
                mapper.insert(entry);
            });
        } catch (RuntimeException e) {
            log.error("写入登录日志失败 tenant={} user={} success={}", tenantId, username, success, e);
        }
    }

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
