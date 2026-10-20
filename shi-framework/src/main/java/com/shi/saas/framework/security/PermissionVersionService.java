package com.shi.saas.framework.security;

import com.shi.saas.framework.tx.AfterCommit;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.List;

/**
 * 权限版本号:让角色、套餐、用户角色的变更对<b>在线用户</b>即时生效,无需重新登录。
 * <p>三个计数器(Redis):全局(菜单/套餐变更影响多个租户)、租户(角色变更)、用户(分配角色、换部门)。
 * 登录时把三者拼成版本串存进会话主体;之后每个请求比对当前版本,不一致就重载权限(见 {@link PermissionVersionFilter})。
 * <p>约定:
 * <ul>
 *   <li>先读版本、再加载权限:加载期间发生的变更会使下一次请求再次重载,不会丢失;</li>
 *   <li>变更后的递增在事务提交之后执行({@link AfterCommit}),避免别的请求读到未提交的旧数据却记下新版本;</li>
 *   <li>计数器与会话在同一个 Redis,若 Redis 被清空,所有会话同时失效,不存在版本回退后碰撞的问题。</li>
 * </ul>
 */
public class PermissionVersionService {

    private final StringRedisTemplate redis;
    private final String prefix;

    public PermissionVersionService(StringRedisTemplate redis, String keyPrefix) {
        this.redis = redis;
        this.prefix = keyPrefix;
    }

    /** 当前版本串 "全局.租户.用户"。 */
    public String current(long tenantId, long userId) {
        List<String> values = redis.opsForValue().multiGet(List.of(globalKey(), tenantKey(tenantId), userKey(tenantId, userId)));
        return value(values, 0) + "." + value(values, 1) + "." + value(values, 2);
    }

    /** 某个租户内的角色、菜单授权、数据范围变更:该租户所有在线用户下次请求时重载。 */
    public void bumpTenant(long tenantId) {
        AfterCommit.run(() -> redis.opsForValue().increment(tenantKey(tenantId)));
    }

    /**
     * 同一个 marker 只推进一次租户版本,返回是否真的推进了。给定时任务用:多实例同时扫描、或扫描窗口重叠时不会重复推进。
     * 没有事务可言(定时任务里没有业务写入),所以直接递增;递增失败时撤销 marker,下一轮重试。
     */
    public boolean bumpTenantOnce(long tenantId, String marker, java.time.Duration ttl) {
        String key = prefix + "pv:once:" + tenantId + ":" + marker;
        if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, "1", ttl))) {
            return false;
        }
        try {
            redis.opsForValue().increment(tenantKey(tenantId));
        } catch (RuntimeException e) {
            redis.delete(key);
            throw e;
        }
        return true;
    }

    /** 某个用户的角色、部门变更。 */
    public void bumpUser(long tenantId, long userId) {
        AfterCommit.run(() -> redis.opsForValue().increment(userKey(tenantId, userId)));
    }

    /** 全局菜单、套餐变更:所有在线用户下次请求时重载。 */
    public void bumpGlobal() {
        AfterCommit.run(() -> redis.opsForValue().increment(globalKey()));
    }

    private String globalKey() {
        return prefix + "pv:g";
    }

    private String tenantKey(long tenantId) {
        return prefix + "pv:t:" + tenantId;
    }

    private String userKey(long tenantId, long userId) {
        return prefix + "pv:u:" + tenantId + ":" + userId;
    }

    private static String value(List<String> values, int index) {
        String v = values == null || values.size() <= index ? null : values.get(index);
        return v == null ? "0" : v;
    }
}
