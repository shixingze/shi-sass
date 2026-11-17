package com.shi.saas.framework.plugin;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 插件的运行态:装了哪些、配了停用哪些、因此真正生效的是哪些。
 *
 * <p>三个集合的区别是有实际用途的,不要合并:
 * <ul>
 *   <li>{@link #installed()} —— jar 在不在(classpath 上有没有它的 {@link PluginMenuContributor});</li>
 *   <li>{@link #disabled()} —— 运维通过 {@code shi.plugin.disabled-plugins} 关掉了哪些(比如按客户灰度下线一条业务线);</li>
 *   <li>{@link #enabled()} —— 两者相减:菜单过滤、权限加载、接口拦截都用它。</li>
 * </ul>
 *
 * <p>为什么"停用"不靠删 jar:删 jar 意味着重新部署和重新验证依赖;停用只是改一行配置 + 重启,
 * 而且数据、授权、菜单全部保留,取消停用后立刻恢复。
 *
 * <p>事实来源依然是 Bean,不引入配置文件清单:装了但没声明菜单的插件,本来就没有可被关掉的入口。
 */
public class PluginRegistry {

    private final Set<String> installed;
    private final Set<String> disabled;
    private final Set<String> enabled;

    public PluginRegistry(Collection<PluginMenuContributor> contributors, Collection<String> disabledPlugins) {
        this.installed = contributors.stream()
                .map(PluginMenuContributor::pluginId)
                .filter(PluginRegistry::present)
                .collect(Collectors.toUnmodifiableSet());
        this.disabled = disabledPlugins == null ? Set.of() : disabledPlugins.stream()
                .filter(PluginRegistry::present)
                .map(String::trim)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        this.enabled = installed.stream()
                .filter(id -> !this.disabled.contains(id))
                .collect(Collectors.toUnmodifiableSet());
    }

    /** 装了的插件。 */
    public Set<String> installed() {
        return installed;
    }

    /** 配置里要求停用的插件(可能包含没装的名字,便于发现拼写错误)。 */
    public Set<String> disabled() {
        return Collections.unmodifiableSet(disabled);
    }

    /** 真正生效的插件 = 装了 且 没被停用。菜单与权限按它过滤。 */
    public Set<String> enabled() {
        return enabled;
    }

    public boolean isInstalled(String pluginId) {
        return pluginId != null && installed.contains(pluginId);
    }

    public boolean isDisabled(String pluginId) {
        return pluginId != null && disabled.contains(pluginId);
    }

    /**
     * 这条菜单(或它承载的权限点)现在是否生效。
     *
     * @param menuPluginId 菜单归属;{@code null}/空白 表示核心菜单,永远生效
     */
    public boolean isEnabled(String menuPluginId) {
        if (!present(menuPluginId)) {
            return true;
        }
        return installed.contains(menuPluginId) && !disabled.contains(menuPluginId);
    }

    private static boolean present(String id) {
        return id != null && !id.isBlank();
    }
}