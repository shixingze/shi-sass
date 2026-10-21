package com.shi.saas.framework.job;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.scheduling.support.CronTrigger;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ScheduledFuture;

/**
 * 把 {@link JobStore} 里启用的任务注册到调度线程池,并让配置变更在所有节点生效。
 * <p>每个节点都注册全部启用的任务;同一时刻只有拿到分布式锁的节点真正执行(见 {@link JobExecutor})。
 * 每隔 {@code syncInterval}(默认 30 秒)对照存储里的任务重新同步一次:新增、修改 cron / 参数、
 * 停用、删除都会在其他节点最迟一个同步周期内生效;本节点上的修改用 {@link #syncNow()} 立即同步。
 * <p>配置:{@code shi.job.scheduler.enabled}(默认 true,设为 false 则本节点不自动调度,手动执行仍可用)、
 * {@code shi.job.timezone}(cron 解释所用的时区,默认 UTC,与全项目的 UTC 约定一致)。
 * 没有 {@link JobStore} 实现时什么也不做。
 */
public class JobScheduler {

    private static final Logger log = LoggerFactory.getLogger(JobScheduler.class);

    private record Registration(int version, ScheduledFuture<?> future) {
    }

    private final TaskScheduler taskScheduler;
    private final JobStore store;
    private final JobExecutor executor;
    private final boolean enabled;
    private final ZoneId zone;
    private final Duration syncInterval;

    /** 任务 ID → 当前注册。只在 synchronized 方法里读写。 */
    private final Map<Long, Registration> registered = new HashMap<>();
    private volatile ScheduledFuture<?> syncFuture;

    /** @param store 可为 null:没有存储实现时调度器不工作 */
    public JobScheduler(TaskScheduler taskScheduler, JobStore store, JobExecutor executor,
                        boolean enabled, ZoneId zone, Duration syncInterval) {
        this.taskScheduler = taskScheduler;
        this.store = store;
        this.executor = executor;
        this.enabled = enabled;
        this.zone = zone;
        this.syncInterval = syncInterval;
    }

    public ZoneId zone() {
        return zone;
    }

    /** 应用就绪后调用(由自动配置挂在 ApplicationReadyEvent 上)。 */
    public void start() {
        if (store == null) {
            log.info("没有 JobStore 实现,定时任务调度未启用");
            return;
        }
        if (!enabled) {
            log.info("定时任务自动调度已关闭(shi.job.scheduler.enabled=false),仅支持手动执行");
            return;
        }
        sync();
        syncFuture = taskScheduler.scheduleWithFixedDelay(this::syncQuietly, Instant.now().plus(syncInterval), syncInterval);
    }

    public synchronized void stop() {
        if (syncFuture != null) {
            syncFuture.cancel(false);
        }
        registered.values().forEach(r -> r.future().cancel(false));
        registered.clear();
    }

    /** 立即异步执行一次(手动触发)。 */
    public void runNow(long jobId, Long operatorId) {
        taskScheduler.schedule(() -> executor.execute(jobId, true, operatorId), Instant.now());
    }

    /** 本节点上的任务变更后立即同步;自动调度关闭或没有存储时什么也不做。 */
    public void syncNow() {
        if (enabled && store != null) {
            syncQuietly();
        }
    }

    private void syncQuietly() {
        try {
            sync();
        } catch (RuntimeException e) {
            // 下一个周期重试;不能让异常终止同步任务
            log.warn("同步定时任务失败,下一个周期重试", e);
        }
    }

    public synchronized void sync() {
        List<JobDefinition> jobs = store.findEnabled();
        Map<Long, JobDefinition> wanted = new HashMap<>();
        jobs.forEach(j -> wanted.put(j.id(), j));

        // 已停用、已删除、已修改的先取消
        registered.entrySet().removeIf(entry -> {
            JobDefinition job = wanted.get(entry.getKey());
            if (job != null && job.version() == entry.getValue().version()) {
                return false;
            }
            entry.getValue().future().cancel(false);
            return true;
        });

        for (JobDefinition job : jobs) {
            if (registered.containsKey(job.id())) {
                continue;
            }
            try {
                long id = job.id();
                ScheduledFuture<?> future = taskScheduler.schedule(
                        () -> executor.execute(id, false, null), new CronTrigger(job.cronExpression(), zone));
                if (future != null) {
                    registered.put(id, new Registration(job.version(), future));
                }
            } catch (IllegalArgumentException e) {
                // 存储里被手工改成了非法 cron:跳过这一个,不影响其他任务
                log.warn("任务 {} 的 cron 表达式无效,已跳过:{}", job.name(), job.cronExpression());
            }
        }
    }

    /** 下一次触发时间(UTC)。表达式无效返回空。 */
    public Optional<LocalDateTime> nextRun(String cron) {
        if (!CronExpression.isValidExpression(cron)) {
            return Optional.empty();
        }
        ZonedDateTime next = CronExpression.parse(cron).next(ZonedDateTime.now(zone));
        return Optional.ofNullable(next).map(t -> t.withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime());
    }
}
