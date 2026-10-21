package com.shi.saas.framework.job;

import com.shi.saas.framework.job.JobRunner.Outcome;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.InetAddress;
import java.time.Duration;

/**
 * 执行一次任务:加分布式锁 → 记录"运行中" → 调用处理器 → 记录结果。
 * <p>定时触发和手动触发走同一条路径。同一个任务同一时刻全集群只会有一个在跑;
 * 定时触发拿不到锁(别的节点正在跑,或刚跑完)就静默跳过,不记录——否则每个节点每次触发都会产生一行噪音。
 * 处理器抛出的异常记为本次失败,不会向外传播。
 */
public class JobExecutor {

    private static final Logger log = LoggerFactory.getLogger(JobExecutor.class);

    /**
     * 定时触发时锁的最短持有时间,吸收节点间的时钟偏差(见 {@link JobRunner#run(String, Duration, Duration, Runnable)})。
     * 也意味着同一个任务最短每 5 秒执行一次。
     */
    private static final Duration MIN_HOLD = Duration.ofSeconds(5);
    private static final int MESSAGE_MAX = 900;

    private final JobRunner runner;
    private final JobHandlerRegistry handlers;
    private final JobStore store;
    private final String node = hostName();

    /** @param store 可为 null:没有存储实现时 {@link #execute} 一律跳过 */
    public JobExecutor(JobRunner runner, JobHandlerRegistry handlers, JobStore store) {
        this.runner = runner;
        this.handlers = handlers;
        this.store = store;
    }

    /**
     * @param manual     是否手动触发(手动触发即使任务已停用也会执行)
     * @param operatorId 手动触发人,定时触发为 null
     */
    public Outcome execute(long jobId, boolean manual, Long operatorId) {
        JobDefinition job = store == null ? null : store.find(jobId).orElse(null);
        if (job == null || (!manual && !job.enabled())) {
            return Outcome.SKIPPED;
        }
        Duration atMost = Duration.ofSeconds(job.lockAtMostSeconds());
        Duration atLeast = manual || atMost.compareTo(MIN_HOLD) < 0 ? Duration.ZERO : MIN_HOLD;
        return runner.run(lockName(jobId), atMost, atLeast, () -> runRecorded(job, manual, operatorId));
    }

    static String lockName(long jobId) {
        return "job:" + jobId;
    }

    private void runRecorded(JobDefinition job, boolean manual, Long operatorId) {
        long startedNanos = System.nanoTime();
        JobRun run = store.start(job, manual, operatorId, node);
        try {
            JobHandler handler = handlers.find(job.handler())
                    .orElseThrow(() -> new IllegalStateException("处理器未注册:" + job.handler()));
            handler.execute(new JobContext(job.id(), job.params(), manual));
        } catch (RuntimeException | Error e) {
            finish(job, run, startedNanos, false, describe(e));
            throw e;
        }
        finish(job, run, startedNanos, true, null);
    }

    /** 记录结果。这里出错只记日志:不能掩盖处理器本身的异常,也不能让一次成功的执行变成失败。 */
    private void finish(JobDefinition job, JobRun run, long startedNanos, boolean success, String message) {
        int durationMs = (int) Math.min(Integer.MAX_VALUE, (System.nanoTime() - startedNanos) / 1_000_000);
        try {
            store.finish(job, run, success, message, durationMs);
        } catch (RuntimeException e) {
            log.error("记录任务 {} 的执行结果失败", job.name(), e);
        }
    }

    private static String describe(Throwable e) {
        String text = e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
        return text.length() <= MESSAGE_MAX ? text : text.substring(0, MESSAGE_MAX);
    }

    private static String hostName() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            return "unknown";
        }
    }
}
