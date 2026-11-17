package com.shi.saas.module.system.dto.menu;

import java.time.LocalDateTime;

/** 菜单管理使用的完整菜单信息。seed:迁移脚本里的内置菜单(不可删除)。 */
public record MenuResp(
        Long id,
        Long parentId,
        String name,
        Integer type,
        String permission,
        String path,
        String component,
        /** 贡献该菜单的插件标识;核心内置菜单为 null。前端据此显示「插件」标签并把定义视为只读。 */
        String pluginId,
        String icon,
        Integer sort,
        Integer visible,
        Integer keepAlive,
        Integer status,
        boolean seed,
        LocalDateTime createdAt) {
}
