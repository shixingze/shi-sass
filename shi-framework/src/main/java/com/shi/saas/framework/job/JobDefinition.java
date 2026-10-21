package com.shi.saas.framework.job;

/**
 * 调度器眼里的一个任务:只含"何时、跑什么、怎么锁"所需的信息,与任务存在哪里无关。
 *
 * @param version 任务被修改一次就变一次;调度器靠它发现配置变更并重新注册
 */
public record JobDefinition(
        long id,
        String name,
        String handler,
        String params,
        String cronExpression,
        boolean enabled,
        int lockAtMostSeconds,
        int version) {
}
