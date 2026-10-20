package com.shi.saas.test;

import org.junit.jupiter.api.Assumptions;
import org.springframework.test.context.DynamicPropertyRegistry;

import java.util.UUID;

/**
 * 集成测试用的 Redis。通过环境变量/系统属性 {@code SHI_IT_REDIS_HOST}、{@code SHI_IT_REDIS_PORT} 指定;
 * 没有设置则整体跳过(不会默认连接本机 6379,避免污染你正在使用的 Redis)。
 * 每个 JVM 使用随机的键前缀与会话命名空间,多个测试进程同时运行也互不干扰。
 */
public final class RedisTestSupport {

    private static final String RUN_ID = UUID.randomUUID().toString().replace("-", "").substring(0, 8);

    private RedisTestSupport() {
    }

    public static boolean available() {
        return setting("SHI_IT_REDIS_HOST") != null || setting("SHI_IT_REDIS_PORT") != null;
    }

    public static void assumeAvailable() {
        Assumptions.assumeTrue(available(),
                "未配置 Redis:请设置 SHI_IT_REDIS_HOST / SHI_IT_REDIS_PORT");
    }

    public static void register(DynamicPropertyRegistry registry) {
        register(registry, "shared");
    }

    /** scope 用于隔离同一 JVM 里不同测试类的限流计数与会话(例如两个类都从 127.0.0.1 登录)。 */
    public static void register(DynamicPropertyRegistry registry, String scope) {
        if (!available()) {
            return;
        }
        String host = setting("SHI_IT_REDIS_HOST");
        String port = setting("SHI_IT_REDIS_PORT");
        String prefix = "shi:it:" + RUN_ID + ":" + scope + ":";
        registry.add("spring.data.redis.host", () -> host == null ? "127.0.0.1" : host);
        registry.add("spring.data.redis.port", () -> port == null ? "6379" : port);
        registry.add("shi.security.redis-key-prefix", () -> prefix);
        registry.add("spring.session.redis.namespace", () -> prefix + "session");
    }

    /** 以命令行参数形式(最高优先级)返回 Redis 配置,用于手工启动的第二个 Spring 上下文。 */
    public static String[] arguments(String scope) {
        String host = setting("SHI_IT_REDIS_HOST");
        String port = setting("SHI_IT_REDIS_PORT");
        String prefix = "shi:it:" + RUN_ID + ":" + scope + ":";
        return new String[]{
                "--spring.data.redis.host=" + (host == null ? "127.0.0.1" : host),
                "--spring.data.redis.port=" + (port == null ? "6379" : port),
                "--shi.security.redis-key-prefix=" + prefix,
                "--spring.session.redis.namespace=" + prefix + "session"};
    }

    private static String setting(String key) {
        String value = System.getProperty(key);
        if (value == null || value.isBlank()) {
            value = System.getenv(key);
        }
        return value == null || value.isBlank() ? null : value;
    }
}
