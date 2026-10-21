package com.shi.saas.framework.job;

import java.util.List;
import java.util.Optional;

/**
 * 任务的存储。框架只负责调度与执行,任务定义和执行记录存在哪里由实现决定
 * (系统模块用 MyBatis 存在 {@code sys_job} / {@code sys_job_log};同 {@code AuditSink} 的分工)。
 * 没有任何实现时调度器不工作,只记一条日志。
 */
public interface JobStore {

    /** 所有启用的任务。 */
    List<JobDefinition> findEnabled();

    /** 按 ID 取任务(含已停用的);不存在或已删除返回空。 */
    Optional<JobDefinition> find(long id);

    /**
     * 记录一次执行开始(状态"运行中")。
     *
     * @param manual     是否手动触发
     * @param operatorId 手动触发人,定时触发为 null
     * @param node       执行节点
     */
    JobRun start(JobDefinition job, boolean manual, Long operatorId, String node);

    /**
     * 记录一次执行结束,并更新任务上"最近一次执行"的摘要。
     *
     * @param message 失败原因,成功为 null
     */
    void finish(JobDefinition job, JobRun run, boolean success, String message, int durationMs);
}
