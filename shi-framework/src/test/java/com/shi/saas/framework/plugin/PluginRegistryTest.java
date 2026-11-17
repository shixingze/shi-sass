package com.shi.saas.framework.plugin;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 插件运行态:装了 / 停用了 / 真正生效,三者不要混为一谈。 */
class PluginRegistryTest {

    @Test
    void derivesInstalledFromContributors() {
        PluginRegistry registry = new PluginRegistry(List.of(plugin("demo"), plugin("crm")), List.of());

        assertThat(registry.installed()).containsExactlyInAnyOrder("demo", "crm");
        assertThat(registry.enabled()).containsExactlyInAnyOrder("demo", "crm");
        assertThat(registry.disabled()).isEmpty();
    }

    @Test
    void disabledPluginStaysInstalledButIsNotEnabled() {
        PluginRegistry registry = new PluginRegistry(List.of(plugin("demo"), plugin("crm")), List.of("demo"));

        assertThat(registry.installed()).contains("demo");
        assertThat(registry.isInstalled("demo")).isTrue();

        assertThat(registry.isDisabled("demo")).isTrue();
        assertThat(registry.enabled()).containsExactly("crm");
        assertThat(registry.isEnabled("demo")).isFalse();
    }

    @Test
    void coreMenusAreAlwaysEnabled() {
        PluginRegistry registry = new PluginRegistry(List.of(), List.of("demo"));

        assertThat(registry.isEnabled(null)).isTrue();
        assertThat(registry.isEnabled("")).isTrue();
        assertThat(registry.isEnabled("  ")).isTrue();
    }

    @Test
    void uninstalledPluginIsNotEnabled() {
        PluginRegistry registry = new PluginRegistry(List.of(), List.of());

        assertThat(registry.isInstalled("demo")).isFalse();
        assertThat(registry.isEnabled("demo")).isFalse();
    }

    /** 配置里写了但不存在的插件:保留在 disabled 里,便于启动日志提示"拼写错误?" */
    @Test
    void keepsConfiguredNamesThatAreNotInstalled() {
        PluginRegistry registry = new PluginRegistry(List.of(), List.of(" typo "));

        assertThat(registry.disabled()).containsExactly("typo");
        assertThat(registry.isDisabled("typo")).isTrue();
        assertThat(registry.enabled()).isEmpty();
    }

    @Test
    void ignoresBlankIdentifiers() {
        PluginRegistry registry = new PluginRegistry(List.of(plugin(" "), plugin("")), List.of(" ", ""));

        assertThat(registry.installed()).isEmpty();
        assertThat(registry.disabled()).isEmpty();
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
