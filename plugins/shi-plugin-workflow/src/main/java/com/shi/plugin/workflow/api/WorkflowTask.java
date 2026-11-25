package com.shi.plugin.workflow.api;

import java.time.LocalDateTime;

/** 业务模块看到的最小任务视图(不含引擎概念)。 */
public record WorkflowTask(Long id,
                           Long instanceId,
                           String nodeName,
                           String businessKey,
                           String bizType,
                           String bizId,
                           LocalDateTime createdAt) {
}
