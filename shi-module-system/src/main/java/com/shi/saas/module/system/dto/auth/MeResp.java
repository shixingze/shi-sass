package com.shi.saas.module.system.dto.auth;

import java.util.List;

/**
 * 当前登录用户信息。permissions、menus 仅用于前端体验(按钮显隐、侧栏与路由),服务端始终重新校验。
 * menus 是用户可达的导航树(目录 + 菜单),前端据此生成侧栏和路由。
 * avatar 是头像文件的 ID(可为空),前端按需拼成 {@code /api/v1/auth/avatar?v=<id>}。
 */
public record MeResp(
        Long userId,
        String username,
        String nickname,
        String avatar,
        Long tenantId,
        String tenantCode,
        String tenantName,
        Long deptId,
        boolean mustChangePassword,
        List<String> permissions,
        List<NavMenuResp> menus) {
}
