package com.shi.saas.framework.plugin;

import com.shi.saas.framework.web.NotFoundExplainer;

/**
 * 把"打向已关闭插件的请求"解释成「模块已关闭」。
 *
 * <p>插件的"关闭"有两种,提示文案要分得清,否则运维会被误导:
 * <ul>
 *   <li><b>没装</b>(jar 不在 plugins/ 里)→ 「未安装或已下线」;</li>
 *   <li><b>装了但被配置停用</b>({@code shi.plugin.disabled-plugins})→ 「已被管理员停用」。
 *       这种情况通常根本到不了这里——{@link DisabledPluginFilter} 在更前面就拦了;
 *       这里是兜底,保证任何路径下都不会露出"No static resource"这种话。</li>
 * </ul>
 *
 * <p>只在<b>确实该这么说</b>的时候说:
 * <ul>
 *   <li>路径不在插件命名空间下(如 {@code /api/v1/system/**})→ null,交给通用 404;</li>
 *   <li>插件在装且启用 → null:那是接口路径写错或版本不匹配,不该误报成"模块关闭"。</li>
 * </ul>
 *
 * <p>命名空间约定见 {@code shi.plugin.api-prefix}:插件接口写在 {@code {prefix}/{pluginId}/**} 下。
 */
public class PluginNotFoundExplainer implements NotFoundExplainer {

    private final ShiPluginProperties properties;
    private final PluginRegistry registry;

    public PluginNotFoundExplainer(ShiPluginProperties properties, PluginRegistry registry) {
        this.properties = properties;
        this.registry = registry;
    }

    @Override
    public Explained explain(String path) {
        if (!properties.isExplainClosedModules()) {
            return null;
        }
        String pluginId = PluginPaths.pluginId(properties.getApiPrefix(), path);
        if (pluginId == null) {
            return null;
        }
        if (!registry.isInstalled(pluginId)) {
            return new Explained(PluginErrorCode.MODULE_CLOSED,
                    "请求的模块已关闭:" + pluginId + " 未安装或已下线");
        }
        if (registry.isDisabled(pluginId)) {
            return new Explained(PluginErrorCode.MODULE_CLOSED,
                    "请求的模块已关闭:" + pluginId + " 已被管理员停用");
        }
        return null;
    }
}