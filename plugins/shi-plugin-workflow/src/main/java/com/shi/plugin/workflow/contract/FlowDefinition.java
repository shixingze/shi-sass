package com.shi.plugin.workflow.contract;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 流程契约 —— 设计器、引擎、宿主三方唯一共同的真相源。
 *
 * <p>结构刻意是"节点表 + 边表"而不是嵌套树:
 * <ul>
 *   <li>便于 diff、协同编辑、增量渲染;</li>
 *   <li>并行分支天然表达为多条边,不需要树结构特判;</li>
 *   <li>{@code extensions} 与节点的 {@code extensions} 一起构成逃生舱,外部格式(BPMN di、宿主私有字段)
 *       可以无损往返。</li>
 * </ul>
 *
 * <p><b>升级契约时改 {@code schemaVersion},并在 {@code FlowMigration} 里登记迁移</b>——
 * 已发布版本按发布时的快照执行,所以老实例不会被新契约影响。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record FlowDefinition(String schemaVersion,
                             String key,
                             String name,
                             String description,
                             List<FlowNode> nodes,
                             List<FlowEdge> edges,
                             List<FlowVariable> variables,
                             Map<String, Object> extensions) {

    public static final String DEFAULT_SCHEMA_VERSION = "1.0";

    public FlowDefinition {
        nodes = nodes == null ? List.of() : List.copyOf(nodes);
        edges = edges == null ? List.of() : List.copyOf(edges);
        variables = variables == null ? List.of() : List.copyOf(variables);
        extensions = extensions == null ? Map.of() : extensions;
        schemaVersion = schemaVersion == null ? DEFAULT_SCHEMA_VERSION : schemaVersion;
    }

    public Optional<FlowNode> findNode(String nodeId) {
        return nodes.stream().filter(node -> node.id().equals(nodeId)).findFirst();
    }

    public FlowNode requireNode(String nodeId) {
        return findNode(nodeId).orElseThrow(() -> new IllegalArgumentException("流程里不存在节点:" + nodeId));
    }

    /** 起始节点(校验通过后必然且只有一个)。 */
    public FlowNode startNode() {
        return nodes.stream()
                .filter(node -> NodeType.START.value().equals(node.type()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("流程缺少 start 节点"));
    }

    public List<FlowEdge> outgoing(String nodeId) {
        return edges.stream().filter(edge -> edge.source().equals(nodeId)).toList();
    }

    public List<FlowEdge> incoming(String nodeId) {
        return edges.stream().filter(edge -> edge.target().equals(nodeId)).toList();
    }

    public Optional<FlowEdge> findEdge(String edgeId) {
        return edges.stream().filter(edge -> edge.id().equals(edgeId)).findFirst();
    }

    public List<FlowNode> nodesOfType(String type) {
        return nodes.stream().filter(node -> node.type().equals(type)).toList();
    }
}
