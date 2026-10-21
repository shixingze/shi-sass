package com.shi.saas.module.system.service;

import com.shi.saas.framework.job.JobContext;
import com.shi.saas.framework.job.JobHandler;
import com.shi.saas.module.system.mapper.SysJobLogMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

/**
 * 内置任务:清理超过保留期的执行日志,并结束已中断的"运行中"记录(执行节点宕机时没有机会写结束状态)。
 * 参数为保留天数(1–3650),留空为 30 天。
 */
@Component
public class JobLogCleanupHandler implements JobHandler {

    static final String NAME = "job.log-cleanup";
    private static final int DEFAULT_DAYS = 30;
    private static final int MAX_DAYS = 3650;
    /** 锁最长持有 1 小时(接口上限),所以停留超过它的"运行中"记录一定已经中断。 */
    private static final long STALE_AFTER_SECONDS = 3600 + 120;

    private static final Logger log = LoggerFactory.getLogger(JobLogCleanupHandler.class);

    private final SysJobLogMapper logMapper;

    public JobLogCleanupHandler(SysJobLogMapper logMapper) {
        this.logMapper = logMapper;
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public String description() {
        return "清理超过保留期的任务执行日志;参数为保留天数,默认 30";
    }

    @Override
    public void validateParams(String params) {
        retentionDays(params);
    }

    @Override
    public void execute(JobContext context) {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        int aborted = logMapper.abortStale(now.minusSeconds(STALE_AFTER_SECONDS), now);
        int deleted = logMapper.deleteStartedBefore(now.minusDays(retentionDays(context.params())));
        if (aborted > 0 || deleted > 0) {
            log.info("任务日志清理:删除 {} 条过期记录,结束 {} 条中断记录", deleted, aborted);
        }
    }

    static int retentionDays(String params) {
        if (params == null || params.isBlank()) {
            return DEFAULT_DAYS;
        }
        int days;
        try {
            days = Integer.parseInt(params.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("保留天数必须是整数");
        }
        if (days < 1 || days > MAX_DAYS) {
            throw new IllegalArgumentException("保留天数必须在 1 到 " + MAX_DAYS + " 之间");
        }
        return days;
    }
}
