package com.shi.saas.framework.plugin;

import java.util.List;

/**
 * 插件注册菜单与权限点的扩展点。声明为 Spring Bean 即生效,不需要配置文件、不需要注册表。
 *
 * <p>执行时机:应用启动、所有单例 Bean 创建完成之后、Flyway 迁移结束之后,由
 * {@link ShiPluginMenuRegistrar} 统一落库;每个插件只处理自己的菜单,幂等(按 {@code id} upsert)。
 *
 * <p>约定:
 * <ul>
 *   <li>菜单 id 必须从插件自己的 id 段里分配,不同插件不得复用同一段(见 {@code docs/16-plugin-development.md});</li>
 *   <li>方法会被调用一次,必须是纯函数式的声明,不要在这里查库或做副作用;</li>
 *   <li>插件被移除(从 {@code plugins/} 目录删掉 jar)后,菜单<b>不会</b>被自动删除:
 *       已产生的授权关系属于数据,由管理员在「菜单管理」里处理。</li>
 * </ul>
 *
 * <pre>{@code
 * @Component
 * public class DemoPlugin implements PluginMenuContributor {
 *     @Override public String pluginId() { return "demo"; }
 *     @Override public List<PluginMenu> menus() {
 *         return List.of(PluginMenu.directory(9100, 0, "示例插件", "/plugin-demo", "appstore", 90));
 *     }
 * }
 * }</pre>
 */
public interface PluginMenuContributor {

    /** 插件标识(日志与排障用,建议与 Maven artifactId 的后缀一致)。 */
    String pluginId();

    /** 本插件需要的菜单与权限点,深度优先列出(父节点在前)。 */
    List<PluginMenu> menus();
}
