package com.shi.plugin.workflow.engine;

/**
 * 办理人解析结果。
 *
 * @param assigneeId   指定办理人;null 表示候选人池(角色/部门/所有人)
 * @param assigneeName 展示名
 * @param assigneeExpr 原始表达式
 */
public record ResolvedAssignee(Long assigneeId, String assigneeName, String assigneeExpr) {
}
