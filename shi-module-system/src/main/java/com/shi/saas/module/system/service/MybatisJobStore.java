package com.shi.saas.module.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.shi.saas.framework.job.JobDefinition;
import com.shi.saas.framework.job.JobRun;
import com.shi.saas.framework.job.JobStore;
import com.shi.saas.module.system.entity.SysJob;
import com.shi.saas.module.system.entity.SysJobLog;
import com.shi.saas.module.system.mapper.SysJobLogMapper;
import com.shi.saas.module.system.mapper.SysJobMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

/** 框架 {@link JobStore} 的数据库实现:任务在 {@code sys_job},执行记录在 {@code sys_job_log}(都是全局表)。 */
@Service
public class MybatisJobStore implements JobStore {

    private final SysJobMapper jobMapper;
    private final SysJobLogMapper logMapper;

    public MybatisJobStore(SysJobMapper jobMapper, SysJobLogMapper logMapper) {
        this.jobMapper = jobMapper;
        this.logMapper = logMapper;
    }

    @Override
    public List<JobDefinition> findEnabled() {
        return jobMapper.selectList(new LambdaQueryWrapper<SysJob>().eq(SysJob::getStatus, 0))
                .stream().map(MybatisJobStore::definition).toList();
    }

    @Override
    public Optional<JobDefinition> find(long id) {
        return Optional.ofNullable(jobMapper.selectById(id)).map(MybatisJobStore::definition);
    }

    @Override
    public JobRun start(JobDefinition job, boolean manual, Long operatorId, String node) {
        SysJobLog entry = new SysJobLog();
        entry.setJobId(job.id());
        entry.setJobName(job.name());
        entry.setHandler(job.handler());
        entry.setTriggerType(manual ? SysJobLog.TRIGGER_MANUAL : SysJobLog.TRIGGER_SCHEDULE);
        entry.setStatus(SysJobLog.STATUS_RUNNING);
        entry.setStartedAt(LocalDateTime.now(ZoneOffset.UTC));
        entry.setNode(node);
        entry.setTriggeredBy(operatorId);
        logMapper.insert(entry);
        return new JobRun(entry.getId(), entry.getStartedAt());
    }

    @Override
    public void finish(JobDefinition job, JobRun run, boolean success, String message, int durationMs) {
        int status = success ? SysJobLog.STATUS_SUCCESS : SysJobLog.STATUS_FAILED;
        SysJobLog patch = new SysJobLog();
        patch.setId(run.id());
        patch.setStatus(status);
        patch.setFinishedAt(LocalDateTime.now(ZoneOffset.UTC));
        patch.setDurationMs(durationMs);
        patch.setMessage(message);
        logMapper.updateById(patch);
        jobMapper.recordRun(job.id(), run.startedAt(), status, durationMs);
    }

    private static JobDefinition definition(SysJob job) {
        return new JobDefinition(job.getId(), job.getName(), job.getHandler(), job.getParams(), job.getCronExpression(),
                Integer.valueOf(0).equals(job.getStatus()), job.getLockAtMostSeconds(), job.getVersion());
    }
}
