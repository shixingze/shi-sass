package com.shi.saas.module.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.shi.saas.framework.job.JobContext;
import com.shi.saas.framework.job.JobHandler;
import com.shi.saas.framework.security.PermissionVersionService;
import com.shi.saas.module.system.entity.SysTenant;
import com.shi.saas.module.system.mapper.SysTenantMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

/**
 * 租户到期后踢掉在线会话。
 * <p>过期是时间推移,没有事件可以触发,所以定时扫描:找出刚过期(到期时间落在回看窗口内)的启用租户,
 * 对每个租户推进一次租户权限版本——在线用户下次请求重载权限时,{@code UserPrincipalRefresher} 发现租户已过期,会话随即结束。
 * <ul>
 *   <li>延迟上限 = 扫描间隔 + 一次请求:内置任务默认每分钟扫描,可在「定时任务」里修改;</li>
 *   <li>多实例只有一个节点扫描(任务执行器的分布式锁);</li>
 *   <li>同一次到期只推进一次(Redis 标记,锁失效或窗口重叠也不会重复);到期时间被修改后是新的一次到期,会重新推进;</li>
 *   <li>回看窗口只用来补偿服务停机期间错过的到期,超出窗口的租户在登录处已被拒绝,在线会话也早已超时。</li>
 * </ul>
 * 配置:{@code shi.tenant.expiry-sweep.lookback}(默认 {@code PT24H})。触发周期由内置任务「租户到期扫描」的 cron 决定。
 */
@Component
public class TenantExpirySweeper implements JobHandler {

    static final String NAME = "tenant.expiry-sweep";

    private static final Logger log = LoggerFactory.getLogger(TenantExpirySweeper.class);

    private final SysTenantMapper tenantMapper;
    private final PermissionVersionService versions;
    private final Duration lookback;

    public TenantExpirySweeper(SysTenantMapper tenantMapper, PermissionVersionService versions,
                               @Value("${shi.tenant.expiry-sweep.lookback:PT24H}") Duration lookback) {
        this.tenantMapper = tenantMapper;
        this.versions = versions;
        this.lookback = lookback;
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public String description() {
        return "租户到期后使其在线会话失效";
    }

    @Override
    public void execute(JobContext context) {
        int expired = sweep();
        if (expired > 0) {
            log.info("租户到期:已使 {} 个租户的在线会话失效", expired);
        }
    }

    /** 扫描一次,返回本次新推进版本的租户数。sys_tenant 是全局表,不需要租户上下文。 */
    public int sweep() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        // 标记保留得比回看窗口更久,窗口内的租户不会因为标记过期而被重复推进
        Duration markerTtl = lookback.plus(Duration.ofDays(1));
        List<SysTenant> expired = tenantMapper.selectList(new LambdaQueryWrapper<SysTenant>()
                .eq(SysTenant::getStatus, 0)
                .le(SysTenant::getExpireAt, now)
                .gt(SysTenant::getExpireAt, now.minus(lookback)));
        int bumped = 0;
        for (SysTenant tenant : expired) {
            String marker = String.valueOf(tenant.getExpireAt().toInstant(ZoneOffset.UTC).toEpochMilli());
            if (versions.bumpTenantOnce(tenant.getId(), marker, markerTtl)) {
                bumped++;
            }
        }
        return bumped;
    }
}
