package com.shi.plugin.workflow.contract;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.Map;

/**
 * 流程节点。
 *
 * <p>{@code type} 是稳定枚举,{@code props} 是任意对象:新增节点类型只加 type + 自己的 props,
 * 不改契约结构。前端设计器不认识某个 type 时也能原样保存(它只是把 props 当 JSON 传)。
 *
 * @param id         节点 id(图内唯一,建议 nanoid/前缀编号,不要用数组下标)
 * @param type       节点类型
 * @param name       展示名称
 * @param x          画布横坐标(设计器使用,引擎忽略)
 * @param y          画布纵坐标(设计器使用,引擎忽略)
 * @param props      节点配置(审批人、表单、业务回调等)
 * @param extensions 逃生舱:承载 BPMN di、宿主私有字段,引擎不解释
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record FlowNode(String id,
                       String type,
                       String name,
                       Double x,
                       Double y,
                       Map<String, Object> props,
                       Map<String, Object> extensions) {

    public FlowNode {
        props = props == null ? Map.of() : props;
        extensions = extensions == null ? Map.of() : extensions;
        x = x == null ? 0d : x;
        y = y == null ? 0d : y;
    }

    public String str(String key, String fallback) {
        Object value = props.get(key);
        return value == null ? fallback : String.valueOf(value);
    }

    public int intValue(String key, int fallback) {
        Object value = props.get(key);
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return value == null ? fallback : Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public boolean bool(String key, boolean fallback) {
        Object value = props.get(key);
        return value instanceof Boolean b ? b : fallback;
    }

    /** 是否为异步任务(不创建待办、直接执行)。 */
    public boolean isEnabled() {
        return bool("enabled", true);
    }
}
