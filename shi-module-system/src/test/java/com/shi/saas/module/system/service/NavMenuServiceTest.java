package com.shi.saas.module.system.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.shi.saas.framework.plugin.PluginMenu;
import com.shi.saas.framework.plugin.PluginMenuContributor;
import com.shi.saas.framework.plugin.PluginRegistry;
import com.shi.saas.module.system.dto.auth.NavMenuResp;
import com.shi.saas.module.system.entity.SysMenu;
import com.shi.saas.module.system.mapper.SysMenuMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 导航树的插件过滤:插件没装或被停用,它的目录与菜单一起消失;恢复后回来。
 * 只验证"读取时过滤"这一条,不涉及任何写库动作。
 */
class NavMenuServiceTest {

    private final SysMenuMapper menuMapper = mock(SysMenuMapper.class);

    /** LambdaQueryWrapper 依赖实体元数据缓存;离线跑测试要先把 SysMenu 注册进去。 */
    @BeforeAll
    static void initTableInfo() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), SysMenu.class);
    }

    @Test
    void hidesMenusOfUninstalledPlugin() {
        when(menuMapper.selectList(any())).thenReturn(allMenus());

        NavMenuService service = new NavMenuService(menuMapper, registry(List.of(), List.of()));
        List<NavMenuResp> tree = service.tree(List.of("system:user:list", "plugin:demo:gadget:list"));

        assertThat(tree).extracting(NavMenuResp::name).containsExactly("系统管理");
        assertThat(tree.get(0).children()).extracting(NavMenuResp::name).containsExactly("用户管理");
    }

    @Test
    void showsPluginMenusWhenPluginIsInstalled() {
        when(menuMapper.selectList(any())).thenReturn(allMenus());

        NavMenuService service = new NavMenuService(menuMapper, registry(List.of("demo"), List.of()));
        List<NavMenuResp> tree = service.tree(List.of("system:user:list", "plugin:demo:gadget:list"));

        assertThat(tree).extracting(NavMenuResp::name).containsExactly("系统管理", "示例插件");
        assertThat(tree.get(1).children()).extracting(NavMenuResp::name).containsExactly("示例业务");
    }

    /** 配置级停用:jar 还在,但入口同样消失。 */
    @Test
    void hidesMenusOfDisabledPluginEvenThoughItIsInstalled() {
        when(menuMapper.selectList(any())).thenReturn(allMenus());

        NavMenuService service = new NavMenuService(menuMapper, registry(List.of("demo"), List.of("demo")));
        List<NavMenuResp> tree = service.tree(List.of("system:user:list", "plugin:demo:gadget:list"));

        assertThat(tree).extracting(NavMenuResp::name).containsExactly("系统管理");
    }

    /** 核心菜单(plugin_id 为 null)不受影响。 */
    @Test
    void keepsCoreMenusRegardlessOfPlugins() {
        when(menuMapper.selectList(any())).thenReturn(allMenus());

        NavMenuService service = new NavMenuService(menuMapper, registry(List.of(), List.of()));
        List<NavMenuResp> tree = service.tree(List.of("system:user:list"));

        assertThat(tree).hasSize(1);
        assertThat(tree.get(0).name()).isEqualTo("系统管理");
    }

    private static List<SysMenu> allMenus() {
        return List.of(
                menu(1000L, 0L, 1, null, "/system", null, null, 1),
                menu(1001L, 1000L, 2, "system:user:list", "/system/user", "system/user/index", null, 1),
                menu(9100L, 0L, 1, null, "/plugin-demo", null, "demo", 90),
                menu(9101L, 9100L, 2, "plugin:demo:gadget:list", "/plugin-demo/gadget",
                        "plugin-demo/gadget/index", "demo", 1));
    }

    private static SysMenu menu(long id, long parentId, int type, String permission,
                                String path, String component, String pluginId, int sort) {
        SysMenu menu = new SysMenu();
        menu.setId(id);
        menu.setParentId(parentId);
        menu.setName(type == 1 ? (pluginId == null ? "系统管理" : "示例插件") : (pluginId == null ? "用户管理" : "示例业务"));
        menu.setType(type);
        menu.setPermission(permission);
        menu.setPath(path);
        menu.setComponent(component);
        menu.setPluginId(pluginId);
        menu.setIcon(null);
        menu.setSort(sort);
        menu.setVisible(1);
        menu.setKeepAlive(1);
        menu.setStatus(0);
        return menu;
    }

    private static PluginRegistry registry(List<String> installed, List<String> disabled) {
        return new PluginRegistry(installed.stream().map(NavMenuServiceTest::plugin).toList(), disabled);
    }

    private static PluginMenuContributor plugin(String id) {
        return new PluginMenuContributor() {
            @Override
            public String pluginId() {
                return id;
            }

            @Override
            public List<PluginMenu> menus() {
                return List.of();
            }
        };
    }
}
