package com.shi.saas.module.system.policy;

import com.shi.saas.module.system.entity.SysTenant;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

/** 租户能否使用:启用且未过期。登录与在线会话的权限重载共用同一个判断。 */
public final class TenantPolicy {

    private TenantPolicy() {
    }

    public static boolean usable(SysTenant tenant) {
        return tenant != null
                && Integer.valueOf(0).equals(tenant.getStatus())
                && (tenant.getExpireAt() == null || tenant.getExpireAt().isAfter(LocalDateTime.now(ZoneOffset.UTC)));
    }
}
