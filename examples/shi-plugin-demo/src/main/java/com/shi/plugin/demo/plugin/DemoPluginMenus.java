package com.shi.plugin.demo.plugin;

import com.shi.saas.framework.plugin.PluginMenu;
import com.shi.saas.framework.plugin.PluginMenuContributor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 插件自带的菜单与权限点。
 *
 * <p>这是插件"能出现在界面上"的唯一途径:声明成数据,由核心在启动时幂等落库并授予平台套餐与平台管理员角色。
 * 插件不写 {@code sys_} 表(扩展迁移里写核心表会被 {@code ExtMigrationLinter} 拒绝)。
 *
 * <p>id 段约定见 {@code docs/16-plugin-development.md}:示例插件占 9100-9199。
 */
@Component
public class DemoPluginMenus implements PluginMenuContributor {

    public static final long MENU_ID = 9101L;

    @Override
    public String pluginId() {
        return "demo";
    }

    @Override
    public List<PluginMenu> menus() {
        return List.of(
                PluginMenu.directory(9100, 0, "示例插件", "/plugin-demo", "AppstoreOutlined", 90),
                PluginMenu.menu(9101, 9100, "示例业务", "plugin:demo:gadget:list",
                        "/plugin-demo/gadget", "plugin-demo/gadget/index", "ExperimentOutlined", 1),
                PluginMenu.button(9102, 9101, "新增示例", "plugin:demo:gadget:create", 1),
                PluginMenu.button(9103, 9101, "修改示例", "plugin:demo:gadget:update", 2),
                PluginMenu.button(9104, 9101, "删除示例", "plugin:demo:gadget:delete", 3));
    }
}
