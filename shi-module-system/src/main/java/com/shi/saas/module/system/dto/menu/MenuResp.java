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
        String icon,
        Integer sort,
        Integer visible,
        Integer keepAlive,
        Integer status,
        boolean seed,
        LocalDateTime createdAt) {
}
