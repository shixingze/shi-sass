package com.shi.saas.module.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.PageResult;
import com.shi.saas.common.api.ShiException;
import com.shi.saas.common.util.Like;
import com.shi.saas.framework.audit.AuditContext;
import com.shi.saas.framework.audit.AuditDiff;
import com.shi.saas.framework.job.JobHandler;
import com.shi.saas.framework.job.JobHandlerRegistry;
import com.shi.saas.framework.job.JobScheduler;
import com.shi.saas.framework.security.CurrentUser;
import com.shi.saas.framework.tx.AfterCommit;
import com.shi.saas.module.system.convert.JobConvert;
import com.shi.saas.module.system.dto.job.JobCreateReq;
import com.shi.saas.module.system.dto.job.JobLogQuery;
import com.shi.saas.module.system.dto.job.JobLogResp;
import com.shi.saas.module.system.dto.job.JobMetaResp;
import com.shi.saas.module.system.dto.job.JobQuery;
import com.shi.saas.module.system.dto.job.JobResp;
import com.shi.saas.module.system.dto.job.JobUpdateReq;
import com.shi.saas.module.system.dto.common.StatusReq;
import com.shi.saas.module.system.entity.SysJob;
import com.shi.saas.module.system.entity.SysJobLog;
import com.shi.saas.module.system.mapper.SysJobLogMapper;
import com.shi.saas.module.system.mapper.SysJobMapper;
import com.shi.saas.module.system.policy.PlatformGuard;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

/**
 * 定时任务管理(平台专属)。任务只能引用代码里注册过的 {@link JobHandler},创建后处理器不可修改;
 * 内置任务不可删除。cron 与参数的校验在保存时完成,保存后由 {@link JobScheduler} 注册到调度线程池。
 */
@Service
public class JobService {

    private static final String PLATFORM_ONLY = "定时任务管理只对平台管理员开放";
    private static final int DEFAULT_LOCK_SECONDS = 300;
    /** "运行中"记录超过 锁最长持有时间 + 这段缓冲 就不再视为正在执行(节点宕机留下的残留)。 */
    private static final long RUNNING_GRACE_SECONDS = 60;

    private final SysJobMapper jobMapper;
    private final SysJobLogMapper logMapper;
    private final JobHandlerRegistry handlers;
    private final JobScheduler scheduler;
    private final JobConvert convert;

    public JobService(SysJobMapper jobMapper, SysJobLogMapper logMapper, JobHandlerRegistry handlers,
                      JobScheduler scheduler, JobConvert convert) {
        this.jobMapper = jobMapper;
        this.logMapper = logMapper;
        this.handlers = handlers;
        this.scheduler = scheduler;
        this.convert = convert;
    }

    // ------------------------------------------------------------------ 查询

    public JobMetaResp meta() {
        PlatformGuard.requirePlatformTenant(PLATFORM_ONLY);
        return new JobMetaResp(scheduler.zone().getId(), handlers.all().stream()
                .map(h -> new JobMetaResp.HandlerBrief(h.name(), h.description())).toList());
    }

    public PageResult<JobResp> page(JobQuery query) {
        PlatformGuard.requirePlatformTenant(PLATFORM_ONLY);
        String keyword = Like.escape(query.keyword());
        Page<SysJob> page = jobMapper.selectPage(Page.of(query.page(), query.size()),
                new LambdaQueryWrapper<SysJob>()
                        .and(keyword != null, w -> w.like(SysJob::getName, keyword).or().like(SysJob::getHandler, keyword))
                        .eq(query.status() != null, SysJob::getStatus, query.status())
                        .orderByDesc(SysJob::getBuiltin).orderByAsc(SysJob::getId));
        return new PageResult<>(page.getRecords().stream().map(this::view).toList(),
                page.getTotal(), page.getCurrent(), page.getSize());
    }

    public JobResp get(Long id) {
        PlatformGuard.requirePlatformTenant(PLATFORM_ONLY);
        return view(require(id));
    }

    public PageResult<JobLogResp> pageLogs(JobLogQuery query) {
        PlatformGuard.requirePlatformTenant(PLATFORM_ONLY);
        Page<SysJobLog> page = logMapper.selectPage(Page.of(query.page(), query.size()),
                new LambdaQueryWrapper<SysJobLog>()
                        .eq(query.jobId() != null, SysJobLog::getJobId, query.jobId())
                        .eq(query.status() != null, SysJobLog::getStatus, query.status())
                        .ge(query.from() != null, SysJobLog::getStartedAt, utc(query.from()))
                        .lt(query.to() != null, SysJobLog::getStartedAt, utc(query.to()))
                        .orderByDesc(SysJobLog::getStartedAt).orderByDesc(SysJobLog::getId));
        return new PageResult<>(page.getRecords().stream().map(convert::toLogResp).toList(),
                page.getTotal(), page.getCurrent(), page.getSize());
    }

    // ------------------------------------------------------------------ 新增 / 修改 / 启停 / 删除

    @Transactional
    public JobResp create(JobCreateReq req) {
        PlatformGuard.requirePlatformTenant(PLATFORM_ONLY);
        JobHandler handler = handlers.find(req.handler())
                .orElseThrow(() -> new ShiException(CommonErrorCode.BAD_REQUEST, "处理器未注册:" + req.handler()));
        String params = blankToNull(req.params());
        validateParams(handler, params);

        SysJob job = new SysJob();
        job.setName(req.name().trim());
        job.setHandler(handler.name());
        job.setParams(params);
        job.setCronExpression(requireCron(req.cronExpression()));
        job.setStatus(0);
        job.setLockAtMostSeconds(req.lockAtMostSeconds() == null ? DEFAULT_LOCK_SECONDS : req.lockAtMostSeconds());
        job.setBuiltin(0);
        job.setRemark(req.remark());
        try {
            jobMapper.insert(job);
        } catch (DuplicateKeyException e) {
            throw new ShiException(CommonErrorCode.CONFLICT, "任务名称已存在");
        }
        AuditContext.bizId(job.getId());
        AuditContext.changes(AuditDiff.of(null, job));
        AfterCommit.run(scheduler::syncNow);
        return view(job);
    }

    @Transactional
    public JobResp update(Long id, JobUpdateReq req) {
        PlatformGuard.requirePlatformTenant(PLATFORM_ONLY);
        SysJob current = require(id);

        SysJob patch = new SysJob();
        patch.setId(id);
        patch.setVersion(current.getVersion());
        if (req.name() != null) {
            if (req.name().isBlank()) {
                throw new ShiException(CommonErrorCode.BAD_REQUEST, "任务名称不能为空");
            }
            patch.setName(req.name().trim());
        }
        if (req.cronExpression() != null) {
            patch.setCronExpression(requireCron(req.cronExpression()));
        }
        if (req.params() != null) {
            String params = blankToNull(req.params());
            handlers.find(current.getHandler()).ifPresent(h -> validateParams(h, params));
            // MyBatis-Plus 默认不更新 null:清空参数时写入空串,读取时统一当作无参数
            patch.setParams(params == null ? "" : params);
        }
        patch.setLockAtMostSeconds(req.lockAtMostSeconds());
        patch.setRemark(req.remark());
        try {
            if (jobMapper.updateById(patch) == 0) {
                throw new ShiException(CommonErrorCode.CONFLICT);
            }
        } catch (DuplicateKeyException e) {
            throw new ShiException(CommonErrorCode.CONFLICT, "任务名称已存在");
        }
        SysJob after = require(id);
        AuditContext.changes(AuditDiff.of(current, after));
        AfterCommit.run(scheduler::syncNow);
        return view(after);
    }

    @Transactional
    public JobResp setStatus(Long id, StatusReq req) {
        PlatformGuard.requirePlatformTenant(PLATFORM_ONLY);
        SysJob current = require(id);
        if (req.status().equals(current.getStatus())) {
            return view(current);
        }
        SysJob patch = new SysJob();
        patch.setId(id);
        patch.setVersion(current.getVersion());
        patch.setStatus(req.status());
        if (jobMapper.updateById(patch) == 0) {
            throw new ShiException(CommonErrorCode.CONFLICT);
        }
        SysJob after = require(id);
        AuditContext.changes(AuditDiff.of(current, after));
        AfterCommit.run(scheduler::syncNow);
        return view(after);
    }

    @Transactional
    public void delete(Long id) {
        PlatformGuard.requirePlatformTenant(PLATFORM_ONLY);
        SysJob job = require(id);
        if (Integer.valueOf(1).equals(job.getBuiltin())) {
            throw new ShiException(CommonErrorCode.FORBIDDEN, "内置任务不能删除,可以停用");
        }
        jobMapper.deleteById(id);
        AuditContext.changes(AuditDiff.of(job, null));
        AfterCommit.run(scheduler::syncNow);
    }

    /** 立即异步执行一次(即使任务已停用)。同一个任务正在执行时拒绝。 */
    public void trigger(Long id) {
        PlatformGuard.requirePlatformTenant(PLATFORM_ONLY);
        SysJob job = require(id);
        LocalDateTime notBefore = LocalDateTime.now(ZoneOffset.UTC)
                .minusSeconds(job.getLockAtMostSeconds() + RUNNING_GRACE_SECONDS);
        boolean running = logMapper.selectCount(new LambdaQueryWrapper<SysJobLog>()
                .eq(SysJobLog::getJobId, id)
                .eq(SysJobLog::getStatus, SysJobLog.STATUS_RUNNING)
                .ge(SysJobLog::getStartedAt, notBefore)) > 0;
        if (running) {
            throw new ShiException(CommonErrorCode.CONFLICT, "任务正在执行,请稍后再试");
        }
        scheduler.runNow(id, CurrentUser.userId().orElse(null));
    }

    // ------------------------------------------------------------------ 内部

    private SysJob require(Long id) {
        SysJob job = jobMapper.selectById(id);
        if (job == null) {
            throw new ShiException(CommonErrorCode.NOT_FOUND);
        }
        return job;
    }

    private JobResp view(SysJob job) {
        LocalDateTime next = Integer.valueOf(0).equals(job.getStatus())
                ? scheduler.nextRun(job.getCronExpression()).orElse(null) : null;
        return convert.toResp(job, next);
    }

    private static String requireCron(String cron) {
        String trimmed = cron.trim();
        if (!CronExpression.isValidExpression(trimmed)) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "cron 表达式不合法:需要 6 位(秒 分 时 日 月 周)");
        }
        return trimmed;
    }

    private static void validateParams(JobHandler handler, String params) {
        try {
            handler.validateParams(params);
        } catch (IllegalArgumentException e) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "任务参数不合法:" + e.getMessage());
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /** 条件构造器的参数在判断条件之前就会求值,所以必须容忍 null。 */
    private static LocalDateTime utc(Instant instant) {
        return instant == null ? null : LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
