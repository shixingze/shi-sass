package com.shi.saas.framework.plugin;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 配置级停用的"闸门":请求必须在过滤器这一层就被拦下。
 * 这是"停用"与"只隐藏菜单"的分水岭——只隐藏入口,敲 URL 还是能进。
 */
class DisabledPluginFilterTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ShiPluginProperties properties = new ShiPluginProperties();

    @Test
    void blocksRequestsToDisabledPluginBeforeController() throws Exception {
        DisabledPluginFilter filter = filter(registry(List.of("demo"), List.of("demo")));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/plugin/demo/gadgets");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(404);
        String body = response.getContentAsString(StandardCharsets.UTF_8);
        assertThat(body).contains("\"code\":4404").contains("已被管理员停用");
        // 没有继续往下走:Controller 根本不会被执行
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    void letsEnabledPluginThrough() throws Exception {
        DisabledPluginFilter filter = filter(registry(List.of("demo"), List.of()));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/plugin/demo/gadgets");
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(chain.getRequest()).isNotNull();
    }

    @Test
    void ignoresCoreRequestsAndOtherPlugins() throws Exception {
        DisabledPluginFilter filter = filter(registry(List.of("crm"), List.of("crm")));

        MockFilterChain coreChain = new MockFilterChain();
        filter.doFilter(new MockHttpServletRequest("GET", "/api/v1/system/users"),
                new MockHttpServletResponse(), coreChain);
        assertThat(coreChain.getRequest()).isNotNull();
    }

    /** 停用名单里有、但根本没装的插件:交给统一 404(答"未安装"),过滤器不插手。 */
    @Test
    void doesNotBlockWhenPluginIsNotInstalled() throws Exception {
        DisabledPluginFilter filter = filter(registry(List.of(), List.of("demo")));
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(new MockHttpServletRequest("GET", "/api/v1/plugin/demo/gadgets"),
                new MockHttpServletResponse(), chain);

        assertThat(chain.getRequest()).isNotNull();
    }

    private DisabledPluginFilter filter(PluginRegistry registry) {
        return new DisabledPluginFilter(properties, registry, objectMapper);
    }

    private static PluginRegistry registry(List<String> installed, List<String> disabled) {
        return new PluginRegistry(installed.stream().map(DisabledPluginFilterTest::plugin).toList(), disabled);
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
