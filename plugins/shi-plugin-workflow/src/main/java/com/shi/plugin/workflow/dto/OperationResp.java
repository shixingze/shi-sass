package com.shi.plugin.workflow.dto;

import java.time.LocalDateTime;

/** 流转记录(时间线)。 */
public record OperationResp(String action,
                            String nodeName,
                            String operatorName,
                            String commentText,
                            LocalDateTime createdAt) {
}
