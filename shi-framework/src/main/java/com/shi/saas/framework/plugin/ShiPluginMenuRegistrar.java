package com.shi.saas.framework.plugin;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.util.List;

/**
 * 把插件声明的菜单落库,并把新菜单授予平台套餐与平台管理员角色。
 *
 * <p>为什么由核心来做:扩展迁移被禁止操作 {@code sys_} 表(见 {@code ExtMigrationLinter}),
 * 而插件又必须能自带界面入口。把"写菜单"收敛到这一个小口子,插件不接触核心表,核心也能保证幂等与授权策略一致。
 *
 * <p>幂等性:按菜单 {@code id} 做 {@code INSERT ... ON DUPLICATE KEY UPDATE},只更新名称/路径/组件/图标/排序,
 * <b>不动 {@code deleted}</b>——管理员手工删掉的插件菜单不会被下次重启悄悄复活。
 *
 * <p>归属:每条菜单都写上 {@code plugin_id}。插件卸载后不必改任何状态,读取侧
 * ({@code NavMenuService} / {@code RbacAuthorizationLoader})凭它把这些菜单与权限点过滤掉。
 *
 * <p>执行时机:{@link SmartInitializingSingleton#afterSingletonsInstantiated()},即所有单例创建完成、
 * Flyway 迁移(在 {@code shiFlywayMigrator} 的 afterPropertiesSet 里)已经跑完之后,应用开始接收请求之前。
 */
@Slf4j
public class ShiPluginMenuRegistrar implements SmartInitializingSingleton {

    private static final String UPSERT_MENU = """
            INSERT INTO sys_menu (id, parent_id, name, type, permission, path, component, plugin_id, icon, sort)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON DUPLICATE KEY UPDATE
                parent_id = VALUES(parent_id),
                name = VALUES(name),
                type = VALUES(type),
                permission = VALUES(permission),
                path = VALUES(path),
                component = VALUES(component),
                plugin_id = VALUES(plugin_id),
                icon = VALUES(icon),
                sort = VALUES(sort)
            """;

    private static final String GRANT_PACKAGE = "INSERT IGNORE INTO sys_package_menu (package_id, menu_id) VALUES (?, ?)";
    private static final String GRANT_ROLE = "INSERT IGNORE INTO sys_role_menu (tenant_id, role_id, menu_id) VALUES (?, ?, ?)";

    private final JdbcTemplate jdbc;
    private final List<PluginMenuContributor> contributors;
    private final ShiPluginProperties properties;

    public ShiPluginMenuRegistrar(DataSource dataSource,
                                  List<PluginMenuContributor> contributors,
                                  ShiPluginProperties properties) {
        this.jdbc = new JdbcTemplate(dataSource);
        this.contributors = contributors;
        this.properties = properties;
    }

    @Override
    public void afterSingletonsInstantiated() {
        if (!properties.isRegisterMenus()) {
            log.info("插件菜单注册已关闭(shi.plugin.register-menus=false),仅装配插件 Bean");
            return;
        }
        if (contributors.isEmpty()) {
            // 这一行是排障入口:装不上插件时,先看有没有它。
            // 有 → 插件加载成功但没声明菜单;没有 → 插件 jar 根本没进 classpath(漏了 -Dloader.path)。
            log.info("未发现业务插件:plugins/ 目录为空,或启动时没有指定 -Dloader.path=plugins 指向该目录");
            return;
        }
        for (PluginMenuContributor contributor : contributors) {
            register(contributor);
        }
    }

    private void register(PluginMenuContributor contributor) {
        List<PluginMenu> menus = contributor.menus();
        if (menus == null || menus.isEmpty()) {
            return;
        }
        try {
            for (PluginMenu menu : menus) {
                // plugin_id 是"归属":插件卸载后,导航树与权限加载靠它把这些菜单过滤掉,而不必改 status
                jdbc.update(UPSERT_MENU, menu.id(), menu.parentId(), menu.name(), menu.type().code(),
                        menu.permission(), menu.path(), menu.component(), contributor.pluginId(),
                        menu.icon(), menu.sort());
            }
            int granted = properties.getGrant().isEnabled() ? grant(menus) : 0;
            log.info("插件菜单已注册:plugin={} 菜单 {} 条,新增授权 {} 条", contributor.pluginId(), menus.size(), granted);
        } catch (DataAccessException e) {
            // 菜单表不存在通常意味着数据库还没初始化(Flyway 关闭且未建表)。这种情况不应该阻止应用启动,
            // 但必须留下明确日志:否则表现是"插件装了却没有入口",很难查。
            log.warn("插件 {}({} 条菜单)注册失败,应用继续启动:{}。"
                            + "常见原因:数据库尚未执行迁移(Flyway 关闭或首次部署)、或菜单表结构被改动。",
                    contributor.pluginId(), menus.size(), e.getMessage());
        }
    }

    private int grant(List<PluginMenu> menus) {
        ShiPluginProperties.Grant grant = properties.getGrant();
        int inserted = 0;
        for (PluginMenu menu : menus) {
            inserted += jdbc.update(GRANT_PACKAGE, grant.getPackageId(), menu.id());
            inserted += jdbc.update(GRANT_ROLE, grant.getTenantId(), grant.getRoleId(), menu.id());
        }
        for (String extra : grant.getExtraRoles()) {
            String[] parts = extra.split(":");
            if (parts.length != 2) {
                log.warn("shi.plugin.grant.extra-roles 配置格式应为 租户id:角色id,已忽略:{}", extra);
                continue;
            }
            try {
                long tenantId = Long.parseLong(parts[0].trim());
                long roleId = Long.parseLong(parts[1].trim());
                for (PluginMenu menu : menus) {
                    inserted += jdbc.update(GRANT_ROLE, tenantId, roleId, menu.id());
                }
            } catch (NumberFormatException e) {
                log.warn("shi.plugin.grant.extra-roles 配置不是合法数字,已忽略:{}", extra);
            }
        }
        return inserted;
    }
}
