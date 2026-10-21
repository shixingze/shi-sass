package com.shi.saas.module.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.shi.saas.framework.mybatis.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 定时任务执行日志(全局表)。运行开始时写入"运行中",结束时更新结果;按保留期物理清理。 */
@Getter
@Setter
@TableName("sys_job_log")
public class SysJobLog extends BaseEntity {

    public static final int STATUS_RUNNING = 0;
    public static final int STATUS_SUCCESS = 1;
    public static final int STATUS_FAILED = 2;

    public static final int TRIGGER_SCHEDULE = 1;
    public static final int TRIGGER_MANUAL = 2;

    private Long jobId;
    private String jobName;
    private String handler;
    /** 1 定时,2 手动。 */
    private Integer triggerType;
    /** 0 运行中,1 成功,2 失败。 */
    private Integer status;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
    private Integer durationMs;
    private String message;
    private String node;
    private Long triggeredBy;
}
