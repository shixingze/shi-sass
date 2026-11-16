package com.shi.saas.module.system.dto.auth;

import java.util.List;

/**
 * 当前用户可见的导航树节点(只有目录和菜单,没有按钮)。后端只给出元数据,页面组件由前端按 component 查找。
 * visible=false 的菜单有路由但不出现在侧栏(例如详情页、从别处跳转进入的页面)。
 */
public record NavMenuResp(
        Long id,
        Long parentId,
        String name,
        /* 1 目录 2 菜单 */ Integer type,
        String permission,
        String path,
        String component,
        String icon,
        boolean visible,
        boolean keepAlive,
        List<NavMenuResp> children) {
}
