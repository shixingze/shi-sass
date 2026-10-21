package com.shi.saas.framework.job;

import com.shi.saas.framework.tenant.TenantContext;
import com.shi.saas.framework.web.TraceIdFilter;
import net.javacrumbs.shedlock.core.DefaultLockingTaskExecutor;
import net.javacrumbs.shedlock.core.LockConfiguration;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.core.LockingTaskExecutor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.UUID;
import java.util.function.LongConsumer;

/**
 * 定时任务的统一执行入口:{@code @Scheduled} 负责"什么时候触发",本类负责"触发之后怎么跑"。
 * <ul>
 *   <li><b>多实例互斥</b>:按任务名加分布式锁(默认 Redis),同一时刻只有一个节点执行,其余节点本轮跳过;</li>
 *   <li><b>异常不外溢</b>:任务抛出的异常记日志后吞掉,不会终止调度,下一轮照常触发;</li>
 *   <li><b>租户上下文</b>:定时线程没有租户,访问租户表必须用 {@link #runForTenants} 显式指定,单个租户失败不影响其他租户。</li>
 * </ul>
 * 用法:
 * <pre>{@code
 * @Scheduled(cron = "${shi.xxx.cron:0 0 * * * *}")
 * public void scheduled() {
 *     jobs.run("xxx", Duration.ofMinutes(10), this::doWork);
 * }
 * }</pre>
 * <p>{@code lockAtMostFor} 是节点宕机时锁的兜底释放时间:必须大于任务的最长正常耗时,否则任务还没跑完锁就被别的节点拿走。
 * 任务正常结束会立即释放锁(不必等到 {@code lockAtMostFor})。
 * <p>注意:各节点时钟偏差较大时,"快"的节点会在锁释放后再触发一次——任务本身仍应尽量幂等。
 */
public class JobRunner {

    /** 一次触发的结果。 */
    public enum Outcome {
        /** 拿到锁并执行完成。 */
        SUCCESS,
        /** 别的节点正在执行,本节点跳过。 */
        SKIPPED,
        /** 拿到锁但执行抛出了异常(已记日志)。 */
        FAILED
    }

    private static final Logger log = LoggerFactory.getLogger(JobRunner.class);

    private final LockingTaskExecutor executor;

    public JobRunner(LockProvider lockProvider) {
        this.executor = new DefaultLockingTaskExecutor(lockProvider);
    }

    /** 加锁执行。任务名即锁名,全局唯一,建议 {@code 模块.任务},如 {@code tenant.expiry-sweep}。 */
    public Outcome run(String name, Duration lockAtMostFor, Runnable task) {
        return run(name, lockAtMostFor, Duration.ZERO, task);
    }

    /**
     * 同 {@link #run(String, Duration, Runnable)},另外保证拿到锁后至少持有 {@code lockAtLeastFor}:
     * 各节点时钟有偏差时,"慢"的节点会在任务跑完、锁释放之后才触发同一个 cron 时刻,没有这个下限就会把任务再跑一遍。
     * 下限也同时限制了同一个任务的最短执行间隔。
     */
    public Outcome run(String name, Duration lockAtMostFor, Duration lockAtLeastFor, Runnable task) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("任务名不能为空");
        }
        // 后台线程没有请求带来的 traceId:给这一轮执行分配一个,同一轮的日志才能串起来
        boolean ownTrace = MDC.get(TraceIdFilter.MDC_KEY) == null;
        if (ownTrace) {
            MDC.put(TraceIdFilter.MDC_KEY, "job-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16));
        }
        try {
            return runLocked(name, lockAtMostFor, lockAtLeastFor, task);
        } finally {
            if (ownTrace) {
                MDC.remove(TraceIdFilter.MDC_KEY);
            }
        }
    }

    private Outcome runLocked(String name, Duration lockAtMostFor, Duration lockAtLeastFor, Runnable task) {
        long started = System.nanoTime();
        boolean[] executed = {false};
        // 显式声明 Runnable:否则与 executeWithLock(Task, ...) 重载有歧义
        Runnable locked = () -> {
            executed[0] = true;
            task.run();
        };
        try {
            executor.executeWithLock(locked, new LockConfiguration(Instant.now(), name, lockAtMostFor, lockAtLeastFor));
        } catch (RuntimeException e) {
            // 锁提供者(Redis)不可用同样落到这里:本轮放弃,下一轮重试
            log.warn("定时任务 {} 执行失败,下一轮重试", name, e);
            return Outcome.FAILED;
        }
        if (!executed[0]) {
            log.debug("定时任务 {} 正由其他节点执行,本节点跳过", name);
            return Outcome.SKIPPED;
        }
        log.debug("定时任务 {} 完成,耗时 {} ms", name, (System.nanoTime() - started) / 1_000_000);
        return Outcome.SUCCESS;
    }

    /**
     * 加锁后逐个租户执行,每个租户在自己的租户上下文里跑,单个租户失败只记日志、继续下一个。
     * 只要有一个租户失败,整体结果为 {@link Outcome#FAILED}。
     */
    public Outcome runForTenants(String name, Duration lockAtMostFor, Collection<Long> tenantIds, LongConsumer task) {
        boolean[] anyFailed = {false};
        Outcome outcome = run(name, lockAtMostFor, () -> {
            for (long tenantId : tenantIds) {
                try {
                    TenantContext.runAs(tenantId, () -> task.accept(tenantId));
                } catch (RuntimeException e) {
                    anyFailed[0] = true;
                    log.warn("定时任务 {} 在租户 {} 下执行失败,继续处理其他租户", name, tenantId, e);
                }
            }
        });
        return outcome == Outcome.SUCCESS && anyFailed[0] ? Outcome.FAILED : outcome;
    }
}
