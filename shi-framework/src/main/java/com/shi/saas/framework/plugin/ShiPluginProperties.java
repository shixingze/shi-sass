package com.shi.saas.framework.plugin;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * 插件运行时配置。默认值保证"插件丢进 plugins/ 就能用",不需要使用者改任何配置。
 */
@ConfigurationProperties("shi.plugin")
public class ShiPluginProperties {

    /** 是否把插件声明的菜单与权限点写入 {@code sys_menu}。关掉后插件 Bean 照常生效,只是界面入口需要手工建。 */
    private boolean registerMenus = true;

    /**
     * 插件接口的统一前缀。约定:插件接口必须写在 {@code {api-prefix}/{pluginId}/**} 下
     * (如 {@code /api/v1/plugin/demo/gadgets}),这样"请求归属于哪个插件"是可判定的,
     * 插件被卸载后才能给出「模块已关闭」而不是通用的 404。
     */
    private String apiPrefix = "/api/v1/plugin";

    /** 插件卸载后,指向它的接口请求是否答复成「模块已关闭」(HTTP 404 + 业务码 4404)。 */
    private boolean explainClosedModules = true;

    /**
     * 配置级停用的插件标识。jar 仍然装着,但它的菜单从侧栏消失、权限点不计入、接口一律 404。
     * 适合按客户灰度关闭某条业务线:改一行配置 + 重启即可,数据与授权原样保留,取消停用后立刻恢复。
     * <pre>
     * shi:
     *   plugin:
     *     disabled-plugins:
     *       - demo
     * </pre>
     */
    private List<String> disabledPlugins = new ArrayList<>();

    /** 授权策略:新注册的菜单授予给谁。 */
    private final Grant grant = new Grant();

    public boolean isRegisterMenus() {
        return registerMenus;
    }

    public void setRegisterMenus(boolean registerMenus) {
        this.registerMenus = registerMenus;
    }

    public String getApiPrefix() {
        return apiPrefix;
    }

    public void setApiPrefix(String apiPrefix) {
        this.apiPrefix = apiPrefix;
    }

    public boolean isExplainClosedModules() {
        return explainClosedModules;
    }

    public void setExplainClosedModules(boolean explainClosedModules) {
        this.explainClosedModules = explainClosedModules;
    }

    public List<String> getDisabledPlugins() {
        return disabledPlugins;
    }

    public void setDisabledPlugins(List<String> disabledPlugins) {
        this.disabledPlugins = disabledPlugins;
    }

    public Grant getGrant() {
        return grant;
    }

    public static class Grant {

        /** 是否自动授权。关掉后新菜单只在菜单管理里可见,需要管理员手工分配给套餐与角色。 */
        private boolean enabled = true;

        /** 平台内置套餐 id(种子数据固定为 1)。插件菜单默认进这个套餐,业务租户的套餐按需自行勾选。 */
        private long packageId = 1L;

        /** 平台租户 id(种子数据固定为 1)。 */
        private long tenantId = 1L;

        /** 平台租户的内置管理员角色 id(种子数据固定为 1)。 */
        private long roleId = 1L;

        /**
         * 额外要授权的角色:{@code "租户id:角色id"},用于"插件装好后业务租户的管理员立刻能看到"的场景。
         * 默认空:业务租户的菜单授权仍建议走套餐,避免插件绕过套餐边界。
         */
        private List<String> extraRoles = new ArrayList<>();

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public long getPackageId() {
            return packageId;
        }

        public void setPackageId(long packageId) {
            this.packageId = packageId;
        }

        public long getTenantId() {
            return tenantId;
        }

        public void setTenantId(long tenantId) {
            this.tenantId = tenantId;
        }

        public long getRoleId() {
            return roleId;
        }

        public void setRoleId(long roleId) {
            this.roleId = roleId;
        }

        public List<String> getExtraRoles() {
            return extraRoles;
        }

        public void setExtraRoles(List<String> extraRoles) {
            this.extraRoles = extraRoles;
        }
    }
}
