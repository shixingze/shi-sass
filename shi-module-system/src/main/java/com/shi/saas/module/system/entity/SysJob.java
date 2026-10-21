package com.shi.saas.module.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.shi.saas.framework.dataclass.DataClass;
import com.shi.saas.framework.dataclass.Level;
import com.shi.saas.framework.mybatis.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 定时任务(全局表,由平台统一管理)。任务只按名字引用代码中注册的处理器。 */
@Getter
@Setter
@TableName("sys_job")
public class SysJob extends BaseEntity {

    @DataClass(value = Level.PUBLIC, label = "任务名称")
    private String name;
    @DataClass(value = Level.PUBLIC, label = "处理器")
    private String handler;
    @DataClass(value = Level.INTERNAL, label = "任务参数")
    private String params;
    @DataClass(value = Level.INTERNAL, label = "cron 表达式")
    private String cronExpression;
    @DataClass(value = Level.INTERNAL, label = "状态")
    private Integer status;
    @DataClass(value = Level.INTERNAL, label = "锁最长持有秒数")
    private Integer lockAtMostSeconds;
    @DataClass(value = Level.INTERNAL, label = "内置")
    private Integer builtin;
    @DataClass(value = Level.INTERNAL, label = "备注")
    private String remark;

    /** 以下三个字段由执行器在每次运行结束时更新(不经过乐观锁,也不进审计)。 */
    private LocalDateTime lastRunAt;
    private Integer lastStatus;
    private Integer lastDurationMs;
}
