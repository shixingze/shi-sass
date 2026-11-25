package com.shi.plugin.workflow.contract;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.Map;

/**
 * 流程连线。
 *
 * <p>{@code props.condition} 是排他网关的出边条件(SpEL,上下文里有 {@code vars} 与 {@code starter}),
 * {@code props.isDefault=true} 表示默认分支(所有条件都不满足时走它)。
 *
 * @param id         边 id
 * @param source     源节点 id
 * @param target     目标节点 id
 * @param name       连线名称(条件分支通常写成"金额>1000")
 * @param props      边配置
 * @param extensions 逃生舱
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record FlowEdge(String id,
                       String source,
                       String target,
                       String name,
                       Map<String, Object> props,
                       Map<String, Object> extensions) {

    public FlowEdge {
        props = props == null ? Map.of() : props;
        extensions = extensions == null ? Map.of() : extensions;
    }

    public String condition() {
        Object value = props.get("condition");
        return value == null ? "" : String.valueOf(value).trim();
    }

    public boolean isDefault() {
        Object value = props.get("isDefault");
        return value instanceof Boolean b && b;
    }
}
