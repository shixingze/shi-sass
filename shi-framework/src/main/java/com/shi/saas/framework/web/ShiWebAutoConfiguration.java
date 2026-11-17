package com.shi.saas.framework.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.shi.saas.framework.tenant.TenantProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.data.redis.core.StringRedisTemplate;

@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableConfigurationProperties({TenantProperties.class, IdempotencyProperties.class})
public class ShiWebAutoConfiguration {

    /** Long/long 一律序列化为字符串(雪花 ID 超出 JS 安全整数范围)。 */
    @Bean
    public Jackson2ObjectMapperBuilderCustomizer shiLongAsStringCustomizer() {
        return builder -> builder
                .serializerByType(Long.class, ToStringSerializer.instance)
                .serializerByType(Long.TYPE, ToStringSerializer.instance);
    }

    @Bean
    public FilterRegistrationBean<TraceIdFilter> traceIdFilter() {
        FilterRegistrationBean<TraceIdFilter> bean = new FilterRegistrationBean<>(new TraceIdFilter());
        bean.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return bean;
    }

    @Bean
    public GlobalExceptionHandler globalExceptionHandler(ObjectProvider<NotFoundExplainer> notFoundExplainers) {
        return new GlobalExceptionHandler(notFoundExplainers);
    }

    /**
     * 幂等键过滤器。顺序 100:在安全链(默认 -100)之后,这样才拿得到登录主体;
     * 又在业务之前,重复请求根本不会进 Controller。
     */
    @Bean
    public FilterRegistrationBean<IdempotencyFilter> idempotencyFilter(StringRedisTemplate redis,
                                                                      ObjectMapper objectMapper,
                                                                      IdempotencyProperties properties) {
        FilterRegistrationBean<IdempotencyFilter> bean = new FilterRegistrationBean<>(
                new IdempotencyFilter(redis, objectMapper, properties));
        bean.setOrder(100);
        bean.addUrlPatterns("/api/*");
        return bean;
    }
}
