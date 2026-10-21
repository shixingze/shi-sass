package com.shi.saas.framework;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.util.Map;

/**
 * 为使用者项目提供最低优先级的默认值(应用自己的配置总能覆盖):
 * <ul>
 *   <li>Spring Session 使用可按用户名索引的 Redis 仓库(踢人、限制并发会话必需);</li>
 *   <li>关闭 Spring Boot 的单实例 Flyway,由 shi.flyway.* 装配核心 + 扩展两套;</li>
 *   <li>定时任务调度线程池 4 个线程。</li>
 * </ul>
 * 这样扩展项目不需要重复这些容易漏掉的配置。
 */
public class ShiDefaultsEnvironmentPostProcessor implements EnvironmentPostProcessor {

    private static final String SOURCE_NAME = "shiDefaults";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        if (environment.getPropertySources().contains(SOURCE_NAME)) {
            return;
        }
        environment.getPropertySources().addLast(new MapPropertySource(SOURCE_NAME, Map.of(
                "spring.session.redis.repository-type", "indexed",
                "spring.flyway.enabled", "false",
                // 默认只有 1 个调度线程,一个慢任务会拖住所有其他定时任务
                "spring.task.scheduling.pool.size", "4")));
    }
}
