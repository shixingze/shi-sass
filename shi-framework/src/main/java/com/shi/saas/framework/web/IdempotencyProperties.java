package com.shi.saas.framework.web;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 幂等键配置。前缀 {@code shi.idempotency}。
 */
@ConfigurationProperties(prefix = "shi.idempotency")
public class IdempotencyProperties {

    /** 是否启用。默认启用:重复提交是默认风险,不是可选项。 */
    private boolean enabled = true;

    /** 同一个键的保留时长(秒)。默认 600:够覆盖用户重试与前端误双击,又不至于长期占着键。 */
    private long ttlSeconds = 600;

    /** 键的最大长度,超过直接拒绝(不写 Redis)。 */
    private int maxKeyLength = 128;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public long getTtlSeconds() {
        return ttlSeconds;
    }

    public void setTtlSeconds(long ttlSeconds) {
        this.ttlSeconds = ttlSeconds;
    }

    public int getMaxKeyLength() {
        return maxKeyLength;
    }

    public void setMaxKeyLength(int maxKeyLength) {
        this.maxKeyLength = maxKeyLength;
    }
}
