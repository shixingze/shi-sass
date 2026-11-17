package com.shi.saas.framework.plugin;

/**
 * 从请求路径里解析"它属于哪个插件"。
 *
 * <p>集中在一处实现,是因为有两个地方要回答同一个问题:`PluginNotFoundExplainer`(没人接住这条请求时)
 * 与 {@link DisabledPluginFilter}(插件被配置停用时)。两处各写一套路径解析,迟早会不一致。
 *
 * <p>约定见 {@code shi.plugin.api-prefix}:插件接口写在 {@code {prefix}/{pluginId}/**} 下。
 */
final class PluginPaths {

    private PluginPaths() {
    }

    /**
     * @param apiPrefix 插件接口前缀,如 {@code /api/v1/plugin}
     * @param path      请求路径,如 {@code /api/v1/plugin/demo/gadgets}
     * @return 插件标识(如 {@code demo});不在插件命名空间下返回 {@code null}
     */
    static String pluginId(String apiPrefix, String path) {
        if (path == null || apiPrefix == null) {
            return null;
        }
        String prefix = apiPrefix.trim();
        while (prefix.endsWith("/")) {
            prefix = prefix.substring(0, prefix.length() - 1);
        }
        if (prefix.isEmpty() || !path.startsWith(prefix + "/")) {
            return null;
        }
        String rest = path.substring(prefix.length() + 1);
        int slash = rest.indexOf('/');
        String pluginId = slash < 0 ? rest : rest.substring(0, slash);
        return pluginId.isBlank() ? null : pluginId;
    }
}