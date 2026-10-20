package com.shi.saas.framework.security;

import java.util.Arrays;

/**
 * 权限表达式 Bean,名称 {@code ss}:{@code @PreAuthorize("@ss.has('system:user:create')")}。
 * <p>权限集合在登录时加载进会话。服务端是唯一的安全边界,前端 v-permission 只做体验优化。
 */
public class ShiPermissionService {

    public boolean has(String permission) {
        return CurrentUser.principal()
                .map(p -> p.permissions().contains(permission))
                .orElse(false);
    }

    public boolean hasAny(String... permissions) {
        return CurrentUser.principal()
                .map(p -> Arrays.stream(permissions).anyMatch(p.permissions()::contains))
                .orElse(false);
    }

    public boolean hasAll(String... permissions) {
        return CurrentUser.principal()
                .map(p -> Arrays.stream(permissions).allMatch(p.permissions()::contains))
                .orElse(false);
    }
}
