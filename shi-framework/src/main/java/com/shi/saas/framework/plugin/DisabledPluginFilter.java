package com.shi.saas.framework.plugin;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shi.saas.common.api.R;
import com.shi.saas.framework.web.TraceIdFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 被配置停用的插件:请求在过滤器这一层就被拦下,<b>不会进到它的 Controller</b>。
 *
 * <p>为什么必须有这一层:隐藏菜单、减掉权限,只是让入口看不见;直接敲 URL 仍然能打进去,
 * 因为插件的 Bean 还在容器里(停用只是改配置,没有卸载 jar)。那样"停用"就是假的。
 *
 * <p>与"卸载 jar"的行为对齐:同样是 HTTP 404 + 业务码 4404,同样不是错误告警。
 * 区别只在提示文案:这里是"已被管理员停用",那边是"未安装或已下线"。
 *
 * <p>只拦 {@code /api/*};静态资源与 actuator 不受影响。
 */
@Slf4j
public class DisabledPluginFilter extends OncePerRequestFilter {

    private final ShiPluginProperties properties;
    private final PluginRegistry registry;
    private final ObjectMapper objectMapper;

    public DisabledPluginFilter(ShiPluginProperties properties, PluginRegistry registry, ObjectMapper objectMapper) {
        this.properties = properties;
        this.registry = registry;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String pluginId = PluginPaths.pluginId(properties.getApiPrefix(), request.getRequestURI());
        // 只拦"装了但被停用"的插件:没装的插件根本没有路由,交给统一 404(会答"未安装或已下线")
        if (pluginId != null && registry.isInstalled(pluginId) && registry.isDisabled(pluginId)) {
            log.info("已停用模块的请求被拒绝:{}", request.getRequestURI());
            writeClosed(response, pluginId);
            return;
        }
        chain.doFilter(request, response);
    }

    private void writeClosed(HttpServletResponse response, String pluginId) throws IOException {
        R<Void> body = R.fail(PluginErrorCode.MODULE_CLOSED,
                "请求的模块已关闭:" + pluginId + " 已被管理员停用");
        body.setTraceId(MDC.get(TraceIdFilter.MDC_KEY));
        response.setStatus(HttpServletResponse.SC_NOT_FOUND);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getWriter(), body);
    }
}