package com.shi.plugin.workflow.dto;

import java.time.LocalDateTime;

/** 请假单(业务表自己的字段,不含任何流程字段)。 */
public record LeaveResp(Long id,
                        String title,
                        Integer days,
                        String reason,
                        Integer status,
                        String applicantName,
                        LocalDateTime createdAt,
                        Long instanceId,
                        String instanceStatus) {
}
