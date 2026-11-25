package com.shi.plugin.workflow.dto;

import java.time.LocalDateTime;

/** 待办 / 已办任务。 */
public record TaskResp(Long id,
                       Long instanceId,
                       String nodeId,
                       String nodeName,
                       String taskName,
                       Long assigneeId,
                       String assigneeName,
                       String assigneeExpr,
                       String formKey,
                       String status,
                       String outcome,
                       String commentText,
                       LocalDateTime dueAt,
                       LocalDateTime createdAt,
                       LocalDateTime completedAt,
                       String completedName,
                       String defName,
                       String businessKey,
                       String bizType,
                       String bizId,
                       String instanceStatus) {
}
