package com.shi.plugin.workflow.engine;

/** 实例、令牌、任务的状态常量(与迁移脚本里的注释一一对应)。 */
public final class WorkflowStatus {

    private WorkflowStatus() {
    }

    // 实例
    public static final String RUNNING = "RUNNING";
    public static final String COMPLETED = "COMPLETED";
    public static final String REJECTED = "REJECTED";
    public static final String WITHDRAWN = "WITHDRAWN";
    public static final String TERMINATED = "TERMINATED";

    // 令牌
    public static final String TOKEN_ACTIVE = "ACTIVE";
    public static final String TOKEN_WAITING = "WAITING";
    public static final String TOKEN_COMPLETED = "COMPLETED";
    public static final String TOKEN_CANCELLED = "CANCELLED";

    // 任务
    public static final String TASK_PENDING = "PENDING";
    public static final String TASK_COMPLETED = "COMPLETED";
    public static final String TASK_REJECTED = "REJECTED";
    public static final String TASK_CANCELLED = "CANCELLED";

    // 办理结果
    public static final String OUTCOME_APPROVE = "APPROVE";
    public static final String OUTCOME_REJECT = "REJECT";

    // 流转动作
    public static final String ACTION_START = "START";
    public static final String ACTION_ENTER = "ENTER";
    public static final String ACTION_APPROVE = "APPROVE";
    public static final String ACTION_REJECT = "REJECT";
    public static final String ACTION_WITHDRAW = "WITHDRAW";
    public static final String ACTION_COMPLETE = "COMPLETE";
    public static final String ACTION_CANCEL = "CANCEL";
}
