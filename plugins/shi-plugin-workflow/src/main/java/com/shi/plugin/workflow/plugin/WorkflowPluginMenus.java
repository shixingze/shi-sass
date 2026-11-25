package com.shi.plugin.workflow.plugin;

import com.shi.saas.framework.plugin.PluginMenu;
import com.shi.saas.framework.plugin.PluginMenuContributor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 插件自带的菜单与权限点。
 *
 * <p>id 段:本插件占用 <b>9210-9239</b>(demo 是 9100-9199,业务插件段 9200-9999 内申请)。
 * 迁移版本块:插件占用 <b>902</b>(demo 是 901)。
 *
 * <p>权限串形如 {@code plugin:workflow:definition:list},与 Controller 上的 {@code @PreAuthorize} 一字不差。
 */
@Component
public class WorkflowPluginMenus implements PluginMenuContributor {

    public static final String PLUGIN_ID = "workflow";

    @Override
    public String pluginId() {
        return PLUGIN_ID;
    }

    @Override
    public List<PluginMenu> menus() {
        return List.of(
                PluginMenu.directory(9210, 0, "工作流", "/plugin-workflow", "ApartmentOutlined", 91),

                PluginMenu.menu(9211, 9210, "流程定义", "plugin:workflow:definition:list",
                        "/plugin-workflow/definition", "plugin-workflow/definition/index",
                        "ProfileOutlined", 1),
                PluginMenu.menu(9212, 9210, "流程设计器", "plugin:workflow:definition:update",
                        "/plugin-workflow/designer", "plugin-workflow/designer/index",
                        "DeploymentUnitOutlined", 2),
                PluginMenu.menu(9213, 9210, "流程实例", "plugin:workflow:instance:list",
                        "/plugin-workflow/instance", "plugin-workflow/instance/index",
                        "PartitionOutlined", 3),
                PluginMenu.menu(9214, 9210, "待办任务", "plugin:workflow:task:todo",
                        "/plugin-workflow/todo", "plugin-workflow/todo/index",
                        "CarryOutOutlined", 4),
                // 演示"业务绑定":请假单自己建表、自己发起流程、在自己的页面里处理审批
                PluginMenu.menu(9215, 9210, "请假申请(绑定示例)", "plugin:workflow:leave:list",
                        "/plugin-workflow/leave", "plugin-workflow/leave/index",
                        "FileTextOutlined", 5),

                // 流程定义
                // 注意:sys_menu 上有 UNIQUE KEY uk_permission(permission, deleted),同一个权限串只能挂一行。
                // 所以这里不能给"保存草稿"再声明一个同权限的按钮——那样 ON DUPLICATE KEY 会把 9212 菜单本身
                // 改写成按钮,设计器菜单与路由会一起消失(表现为点「设计」404)。设计器整页由 9212 的权限把守。
                PluginMenu.button(9216, 9211, "新增定义", "plugin:workflow:definition:create", 1),
                PluginMenu.button(9218, 9211, "发布流程", "plugin:workflow:definition:publish", 3),
                PluginMenu.button(9219, 9211, "删除定义", "plugin:workflow:definition:delete", 4),

                // 流程实例
                PluginMenu.button(9220, 9213, "发起流程", "plugin:workflow:instance:start", 1),
                PluginMenu.button(9221, 9213, "撤回流程", "plugin:workflow:instance:withdraw", 2),

                // 待办
                PluginMenu.button(9222, 9214, "办理任务", "plugin:workflow:task:complete", 1),

                // 请假演示业务
                PluginMenu.button(9223, 9215, "新建请假", "plugin:workflow:leave:create", 1));
    }
}
