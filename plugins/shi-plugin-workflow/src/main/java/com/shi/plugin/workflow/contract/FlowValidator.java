package com.shi.plugin.workflow.contract;

import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 契约校验器。设计器与后端<b>同一套规则</b>(前端有一份等价实现),保证"画得出来就发布得了"。
 *
 * <p>校验只做结构合法性,不执行任何表达式——条件表达式在运行时由引擎求值,这里只检查"有没有"。
 */
@Component
public class FlowValidator {

    public List<FlowIssue> validate(FlowDefinition definition) {
        List<FlowIssue> issues = new ArrayList<>();

        if (definition.nodes().isEmpty()) {
            issues.add(FlowIssue.ofFlow("流程里没有任何节点"));
            return issues;
        }

        Set<String> nodeIds = new HashSet<>();
        for (FlowNode node : definition.nodes()) {
            if (node.id() == null || node.id().isBlank()) {
                issues.add(FlowIssue.ofFlow("存在没有 id 的节点"));
                continue;
            }
            if (!nodeIds.add(node.id())) {
                issues.add(FlowIssue.ofNode(node.id(), "id", "节点 id 重复"));
            }
            if (node.type() == null || node.type().isBlank()) {
                issues.add(FlowIssue.ofNode(node.id(), "type", "节点缺少类型"));
            }
            if (node.name() == null || node.name().isBlank()) {
                issues.add(FlowIssue.ofNode(node.id(), "name", "节点缺少名称"));
            }
        }

        long startCount = definition.nodes().stream().filter(n -> NodeType.START.value().equals(n.type())).count();
        if (startCount != 1) {
            issues.add(FlowIssue.ofFlow("流程必须有且只有一个开始节点,当前为 " + startCount + " 个"));
        }
        if (definition.nodesOfType(NodeType.END.value()).isEmpty()) {
            issues.add(FlowIssue.ofFlow("流程至少需要一个结束节点"));
        }

        Set<String> edgeIds = new HashSet<>();
        for (FlowEdge edge : definition.edges()) {
            if (edge.id() == null || edge.id().isBlank()) {
                issues.add(FlowIssue.ofFlow("存在没有 id 的连线"));
                continue;
            }
            if (!edgeIds.add(edge.id())) {
                issues.add(FlowIssue.ofEdge(edge.id(), "id", "连线 id 重复"));
            }
            if (!nodeIds.contains(edge.source())) {
                issues.add(FlowIssue.ofEdge(edge.id(), "source", "连线起点不存在:" + edge.source()));
            }
            if (!nodeIds.contains(edge.target())) {
                issues.add(FlowIssue.ofEdge(edge.id(), "target", "连线终点不存在:" + edge.target()));
            }
            if (edge.source().equals(edge.target())) {
                issues.add(FlowIssue.ofEdge(edge.id(), "target", "不允许节点连到自己"));
            }
        }

        for (FlowNode node : definition.nodes()) {
            issues.addAll(validateNode(definition, node));
        }

        // 可达性:从 start 出发走不到的节点,发布后永远不会被执行,属于画错了
        if (startCount == 1) {
            Set<String> reachable = reachableFrom(definition, definition.startNode().id());
            for (FlowNode node : definition.nodes()) {
                if (!reachable.contains(node.id())) {
                    issues.add(FlowIssue.ofNode(node.id(), null, "从开始节点走不到这个节点"));
                }
            }
        }
        return issues;
    }

    /** 校验失败时抛 IllegalArgumentException,消息里带上前若干条问题(供接口直接透出)。 */
    public void validateOrThrow(FlowDefinition definition) {
        List<FlowIssue> issues = validate(definition);
        if (!issues.isEmpty()) {
            int limit = Math.min(issues.size(), 5);
            StringBuilder message = new StringBuilder("流程校验未通过:");
            for (int i = 0; i < limit; i++) {
                message.append("\n").append(i + 1).append(") ").append(issues.get(i));
            }
            if (issues.size() > limit) {
                message.append("\n…共 ").append(issues.size()).append(" 项");
            }
            throw new IllegalArgumentException(message.toString());
        }
    }

    private List<FlowIssue> validateNode(FlowDefinition definition, FlowNode node) {
        List<FlowIssue> issues = new ArrayList<>();
        List<FlowEdge> outgoing = definition.outgoing(node.id());
        List<FlowEdge> incoming = definition.incoming(node.id());
        String type = node.type();

        if (NodeType.START.value().equals(type)) {
            if (outgoing.size() != 1) {
                issues.add(FlowIssue.ofNode(node.id(), null, "开始节点必须只有一条出边"));
            }
            if (!incoming.isEmpty()) {
                issues.add(FlowIssue.ofNode(node.id(), null, "开始节点不能有入边"));
            }
            return issues;
        }
        if (NodeType.END.value().equals(type)) {
            if (!outgoing.isEmpty()) {
                issues.add(FlowIssue.ofNode(node.id(), null, "结束节点不能有出边"));
            }
            return issues;
        }

        if (outgoing.isEmpty()) {
            issues.add(FlowIssue.ofNode(node.id(), null, "非结束节点必须至少有一条出边"));
        }

        if (NodeType.USER_TASK.value().equals(type)) {
            String assignee = node.str("assignee", "");
            if (assignee.isBlank()) {
                issues.add(FlowIssue.ofNode(node.id(), "props.assignee", "审批节点必须设置办理人"));
            }
            if (!validAssignee(assignee)) {
                issues.add(FlowIssue.ofNode(node.id(), "props.assignee",
                        "办理人格式应为 starter / all / user:值 / role:值 / dept:值 / expression:值的其中之一"));
            }
        }
        if (NodeType.SERVICE_TASK.value().equals(type) && node.str("action", "").isBlank()) {
            issues.add(FlowIssue.ofNode(node.id(), "props.action", "服务节点必须配置 action(bean#method)"));
        }
        if (NodeType.EXCLUSIVE_GATEWAY.value().equals(type)) {
            if (outgoing.size() < 2) {
                issues.add(FlowIssue.ofNode(node.id(), null, "排他网关至少要有两条出边"));
            }
            long defaults = outgoing.stream().filter(FlowEdge::isDefault).count();
            if (defaults > 1) {
                issues.add(FlowIssue.ofNode(node.id(), null, "排他网关最多只能有一条默认分支"));
            }
            for (FlowEdge edge : outgoing) {
                if (!edge.isDefault() && edge.condition().isBlank()) {
                    issues.add(FlowIssue.ofEdge(edge.id(), "props.condition", "非默认分支必须配置条件"));
                }
                if (edge.isDefault() && !edge.condition().isBlank()) {
                    issues.add(FlowIssue.ofEdge(edge.id(), "props.condition", "默认分支不需要条件"));
                }
            }
            if (defaults == 0 && outgoing.stream().noneMatch(e -> !e.condition().isBlank())) {
                issues.add(FlowIssue.ofNode(node.id(), null, "排他网关没有任何可用分支"));
            }
        }
        if (NodeType.PARALLEL_GATEWAY.value().equals(type) && outgoing.size() < 2 && incoming.size() < 2) {
            issues.add(FlowIssue.ofNode(node.id(), null, "并行网关至少要分叉或汇聚两条分支"));
        }
        return issues;
    }

    private boolean validAssignee(String assignee) {
        if (assignee.equals("starter") || assignee.equals("all")) {
            return true;
        }
        return assignee.startsWith("user:") || assignee.startsWith("role:")
                || assignee.startsWith("dept:") || assignee.startsWith("expression:");
    }

    private Set<String> reachableFrom(FlowDefinition definition, String startId) {
        Set<String> visited = new HashSet<>();
        Deque<String> queue = new ArrayDeque<>();
        queue.add(startId);
        while (!queue.isEmpty()) {
            String nodeId = queue.poll();
            if (!visited.add(nodeId)) {
                continue;
            }
            for (FlowEdge edge : definition.outgoing(nodeId)) {
                if (!visited.contains(edge.target())) {
                    queue.add(edge.target());
                }
            }
        }
        return visited;
    }
}
