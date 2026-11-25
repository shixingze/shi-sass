package com.shi.plugin.workflow.dto;

import java.util.Map;

/** 办理任务。outcome 为空时按 APPROVE 处理。 */
public record CompleteTaskReq(String outcome, String comment, Map<String, Object> variables) {
}
