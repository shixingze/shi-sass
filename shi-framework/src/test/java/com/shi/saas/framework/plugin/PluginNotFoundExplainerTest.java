package com.shi.saas.framework.plugin;

import com.shi.saas.framework.web.NotFoundExplainer;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** "模块已关闭"只在确实该这么说的时候说,而且要分清"没装"和"被停用"。 */
class PluginNotFoundExplainerTest {

    private final ShiPluginProperties properties = new ShiPluginProperties();

    @Test
    void explainsUninstalledModule() {
        PluginNotFoundExplainer explainer = new PluginNotFoundExplainer(properties, registry());

        NotFoundExplainer.Explained explained = explainer.explain("/api/v1/plugin/demo/gadgets");

        assertThat(explained).isNotNull();
        assertThat(explained.code()).isEqualTo(PluginErrorCode.MODULE_CLOSED);
        assertThat(explained.message()).contains("demo").contains("未安装或已下线");
    }

    /** 装了但被配置停用:提示不能写成"未安装",否则运维会去查 jar */
    @Test
    void distinguishesDisabledModule() {
        PluginNotFoundExplainer explainer = new PluginNotFoundExplainer(properties, registryDisabled("demo"));

        NotFoundExplainer.Explained explained = explainer.explain("/api/v1/plugin/demo/gadgets");

        assertThat(explained).isNotNull();
        assertThat(explained.message()).contains("demo").contains("已被管理员停用");
    }

    @Test
    void doesNotExplainWhenPluginIsInstalledAndEnabled() {
        // 插件在,接口却没人接:那是路径写错或版本不匹配,不该误报成"模块关闭"
        PluginNotFoundExplainer explainer = new PluginNotFoundExplainer(properties, registry("demo"));

        assertThat(explainer.explain("/api/v1/plugin/demo/nope")).isNull();
    }

    @Test
    void ignoresPathsOutsidePluginNamespace() {
        PluginNotFoundExplainer explainer = new PluginNotFoundExplainer(properties, registry());

        assertThat(explainer.explain("/api/v1/system/users")).isNull();
        assertThat(explainer.explain("/actuator/health")).isNull();
        assertThat(explainer.explain("/api/v1/plugin")).isNull();
        assertThat(explainer.explain(null)).isNull();
    }

    @Test
    void canBeTurnedOff() {
        properties.setExplainClosedModules(false);
        PluginNotFoundExplainer explainer = new PluginNotFoundExplainer(properties, registry());

        assertThat(explainer.explain("/api/v1/plugin/demo/gadgets")).isNull();
    }

    @Test
    void toleratesTrailingSlashAndCustomPrefix() {
        properties.setApiPrefix("/api/v1/plugin/");
        PluginNotFoundExplainer explainer = new PluginNotFoundExplainer(properties, registry());
        assertThat(explainer.explain("/api/v1/plugin/demo/gadgets")).isNotNull();

        properties.setApiPrefix("/api/v1/biz");
        PluginNotFoundExplainer custom = new PluginNotFoundExplainer(properties, registry());
        assertThat(custom.explain("/api/v1/biz/contract/orders")).isNotNull();
        assertThat(custom.explain("/api/v1/plugin/demo/gadgets")).isNull();
    }

    private static PluginRegistry registry(String... installedIds) {
        return new PluginRegistry(
                Arrays.stream(installedIds).map(PluginNotFoundExplainerTest::plugin).toList(), List.of());
    }

    private static PluginRegistry registryDisabled(String id) {
        return new PluginRegistry(List.of(plugin(id)), List.of(id));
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
