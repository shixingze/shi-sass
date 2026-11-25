package com.shi.plugin.workflow.contract;

/**
 * 内置节点类型。
 *
 * <p>扩展方式:实现 {@code engine.NodeHandler} 并声明一个新的 type 字符串(例如 {@code "httpCall"}),
 * 引擎在遇到未识别的类型时会从 Spring 容器里取对应的 Handler。新增节点类型<b>不需要改引擎</b>。
 */
public enum NodeType {

    START("start"),
    END("end"),
    USER_TASK("userTask"),
    SERVICE_TASK("serviceTask"),
    EXCLUSIVE_GATEWAY("exclusiveGateway"),
    PARALLEL_GATEWAY("parallelGateway");

    private final String value;

    NodeType(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    /** 是否是网关(网关节点允许出边多于一条)。 */
    public static boolean isGateway(String type) {
        return EXCLUSIVE_GATEWAY.value.equals(type) || PARALLEL_GATEWAY.value.equals(type);
    }

    public static boolean isEnd(String type) {
        return END.value.equals(type);
    }
}
