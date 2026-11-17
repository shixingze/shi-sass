package com.shi.saas.framework.plugin;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import com.fasterxml.jackson.databind.ObjectMapper;

import javax.sql.DataSource;
import java.util.List;

/**
 * 插件接入的装配。
 *
 * <p>没有插件(没有任何 {@link PluginMenuContributor} Bean)时,这里建的都是空转的 Bean,
 * 对核心应用零影响——这是"插件可选"的前提。
 */
@Slf4j
@AutoConfiguration(after = DataSourceAutoConfiguration.class)
@EnableConfigurationProperties(ShiPluginProperties.class)
public class ShiPluginAutoConfiguration {

    /**
     * 菜单注册。只有它受 {@code shi.plugin.register-menus} 控制——
     * 关掉"写菜单"不代表关掉整个插件机制,{@link PluginRegistry} 与拦截器必须始终在场。
     */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "shi.plugin", name = "register-menus", havingValue = "true", matchIfMissing = true)
    public ShiPluginMenuRegistrar shiPluginMenuRegistrar(DataSource dataSource,
                                                         List<PluginMenuContributor> contributors,
                                                         ShiPluginProperties properties) {
        return new ShiPluginMenuRegistrar(dataSource, contributors, properties);
    }

    /**
     * 插件运行态:导航树、权限加载、"模块已关闭"答复、请求拦截都问它。
     */
    @Bean
    @ConditionalOnMissingBean
    public PluginRegistry pluginRegistry(ShiPluginProperties properties,
                                         ObjectProvider<PluginMenuContributor> contributors) {
        PluginRegistry registry = new PluginRegistry(contributors.orderedStream().toList(),
                properties.getDisabledPlugins());
        registry.disabled().stream()
                .filter(id -> !registry.isInstalled(id))
                .forEach(id -> log.warn("shi.plugin.disabled-plugins 里配置了「{}」,但没有找到该插件"
                        + "(拼写错误?或 jar 已被移除)", id));
        if (!registry.disabled().isEmpty()) {
            log.info("按配置停用的插件:{};生效中的插件:{}", registry.disabled(), registry.enabled());
        }
        return registry;
    }

    /**
     * 插件卸载后的"模块已关闭"答复。没有插件时它也只是一个什么都不做的解释器。
     */
    @Bean
    @ConditionalOnMissingBean
    public PluginNotFoundExplainer pluginNotFoundExplainer(ShiPluginProperties properties,
                                                           PluginRegistry pluginRegistry) {
        return new PluginNotFoundExplainer(properties, pluginRegistry);
    }

    /**
     * 配置级停用的插件:请求直接在这里被拦成 404 + 4404,不进 Controller。
     * 顺序紧跟 TraceIdFilter(HIGHEST_PRECEDENCE),这样日志里能带上 traceId。
     */
    @Bean
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    public FilterRegistrationBean<DisabledPluginFilter> disabledPluginFilter(ShiPluginProperties properties,
                                                                             PluginRegistry pluginRegistry,
                                                                             ObjectMapper objectMapper) {
        FilterRegistrationBean<DisabledPluginFilter> bean =
                new FilterRegistrationBean<>(new DisabledPluginFilter(properties, pluginRegistry, objectMapper));
        bean.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        bean.addUrlPatterns("/api/*");
        return bean;
    }
}