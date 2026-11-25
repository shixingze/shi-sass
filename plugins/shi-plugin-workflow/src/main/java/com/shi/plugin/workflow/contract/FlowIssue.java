package com.shi.plugin.workflow.contract;

/**
 * 一条流程校验问题。定位到节点/边 + 字段,而不是一句"流程不合法"——
 * 设计器可以直接把问题画到对应的框上。
 *
 * @param nodeId 节点 id(可能为空)
 * @param edgeId 边 id(可能为空)
 * @param field  字段路径,例如 {@code props.assignee}
 * @param message 人类可读的问题描述
 */
public record FlowIssue(String nodeId, String edgeId, String field, String message) {

    public static FlowIssue ofNode(String nodeId, String field, String message) {
        return new FlowIssue(nodeId, null, field, message);
    }

    public static FlowIssue ofEdge(String edgeId, String field, String message) {
        return new FlowIssue(null, edgeId, field, message);
    }

    public static FlowIssue ofFlow(String message) {
        return new FlowIssue(null, null, null, message);
    }

    @Override
    public String toString() {
        String where = nodeId != null ? "节点[" + nodeId + "]" : (edgeId != null ? "连线[" + edgeId + "]" : "流程");
        return where + (field == null ? ":" : "." + field + ":") + message;
    }
}
