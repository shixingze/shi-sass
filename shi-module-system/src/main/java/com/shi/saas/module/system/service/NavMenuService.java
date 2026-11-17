package com.shi.saas.module.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.shi.saas.framework.plugin.PluginRegistry;
import com.shi.saas.module.system.dto.auth.NavMenuResp;
import com.shi.saas.module.system.entity.SysMenu;
import com.shi.saas.module.system.mapper.SysMenuMapper;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 导航树:前端侧栏与路由的唯一来源。
 * <ul>
 *   <li>可达的菜单 = 启用的菜单,且用户有它的权限点(权限集合本身已经是"角色菜单 ∩ 套餐菜单 ∩ 启用菜单",
 *       所以套餐上限、角色授权、菜单停用都自然体现在这里);</li>
 *   <li>目录没有权限点,只在有可达后代时出现;停用的目录连同其下菜单一起从导航中隐藏(接口权限不受影响);</li>
 *   <li>按钮不进入导航树,仍然只通过 permissions 控制显隐;</li>
 *   <li>结果随用户的权限快照走:权限被重载时,前端重新拉取 /auth/me 即同时刷新导航。</li>
 *   <li><b>已卸载或被停用插件的菜单在这里被过滤掉</b>:查库时按 {@code plugin_id} 判断归属,当前进程没装
 *       这个插件、或它被 {@code shi.plugin.disabled-plugins} 停用了,就不进候选集(见 {@link PluginRegistry})。
 *       不写库、不改 status,恢复后自然回来。</li>
 * </ul>
 */
@Service
public class NavMenuService {

    private static final int DIRECTORY = 1;
    private static final int MENU = 2;

    private final SysMenuMapper menuMapper;
    private final PluginRegistry plugins;

    public NavMenuService(SysMenuMapper menuMapper, PluginRegistry plugins) {
        this.menuMapper = menuMapper;
        this.plugins = plugins;
    }

    public List<NavMenuResp> tree(Collection<String> permissions) {
        // 已按 sort, id 排序:同级节点的顺序就是插入顺序
        List<SysMenu> candidates = menuMapper.selectList(new LambdaQueryWrapper<SysMenu>()
                        .in(SysMenu::getType, DIRECTORY, MENU)
                        .eq(SysMenu::getStatus, 0)
                        .orderByAsc(SysMenu::getSort).orderByAsc(SysMenu::getId))
                // 归属插件没装或已停用 → 整条链(目录/菜单)都不进候选,后代自然也跟着消失
                .stream()
                .filter(menu -> plugins.isEnabled(menu.getPluginId()))
                .toList();
        Map<Long, SysMenu> byId = new HashMap<>();
        candidates.forEach(m -> byId.put(m.getId(), m));

        // 可达的菜单,以及从它们向上的、全部启用的目录链
        Set<Long> included = new HashSet<>();
        for (SysMenu menu : candidates) {
            if (menu.getType() == MENU && menu.getPermission() != null && permissions.contains(menu.getPermission())
                    && ancestorsEnabled(menu, byId)) {
                for (SysMenu node = menu; node != null; node = byId.get(node.getParentId())) {
                    included.add(node.getId());
                }
            }
        }

        Map<Long, List<SysMenu>> byParent = new LinkedHashMap<>();
        for (SysMenu menu : candidates) {
            if (included.contains(menu.getId())) {
                byParent.computeIfAbsent(menu.getParentId(), k -> new java.util.ArrayList<>()).add(menu);
            }
        }
        return build(0L, byParent);
    }

    private static List<NavMenuResp> build(long parentId, Map<Long, List<SysMenu>> byParent) {
        return byParent.getOrDefault(parentId, List.of()).stream()
                .map(menu -> new NavMenuResp(menu.getId(), menu.getParentId(), menu.getName(), menu.getType(),
                        menu.getPermission(), menu.getPath(), menu.getComponent(), menu.getIcon(),
                        !Integer.valueOf(0).equals(menu.getVisible()), !Integer.valueOf(0).equals(menu.getKeepAlive()),
                        build(menu.getId(), byParent)))
                .toList();
    }

    /** 上级目录链全部存在且启用。 */
    private static boolean ancestorsEnabled(SysMenu menu, Map<Long, SysMenu> byId) {
        Long parentId = menu.getParentId();
        Set<Long> seen = new HashSet<>();
        while (parentId != null && parentId != 0L) {
            SysMenu parent = byId.get(parentId);
            if (parent == null || parent.getType() != DIRECTORY || !seen.add(parentId)) {
                return false;
            }
            parentId = parent.getParentId();
        }
        return true;
    }
}
