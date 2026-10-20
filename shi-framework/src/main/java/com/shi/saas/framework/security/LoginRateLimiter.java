package com.shi.saas.framework.security;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Duration;
import java.util.List;

/**
 * 基于 Redis 的固定窗口计数限流。INCR 与 EXPIRE 在同一个 Lua 脚本里执行,
 * 避免进程在两步之间崩溃导致计数键永不过期(会造成永久封禁)。
 */
public class LoginRateLimiter {

    private static final RedisScript<Long> INCR_WITH_TTL = new DefaultRedisScript<>("""
            local c = redis.call('INCR', KEYS[1])
            if c == 1 then redis.call('EXPIRE', KEYS[1], ARGV[1]) end
            return c
            """, Long.class);

    private final StringRedisTemplate redis;
    private final String prefix;

    public LoginRateLimiter(StringRedisTemplate redis, String prefix) {
        this.redis = redis;
        this.prefix = prefix;
    }

    /** 记录一次尝试;返回 true 表示仍在限额内。 */
    public boolean tryAcquire(String key, int limit, Duration window) {
        Long count = redis.execute(INCR_WITH_TTL, List.of(prefix + key), String.valueOf(Math.max(1, window.toSeconds())));
        return count != null && count <= limit;
    }

    public void reset(String key) {
        redis.delete(prefix + key);
    }
}
