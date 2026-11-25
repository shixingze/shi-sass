package com.shi.plugin.workflow.engine;

/**
 * 自定义节点类型扩展点。
 *
 * <p>实现类注册为 Spring Bean 后,流程 JSON 里就可以使用新的 {@code type};引擎的 switch 不需要改。
 * 内置类型(start/end/userTask/serviceTask/exclusiveGateway/parallelGateway)由引擎自己处理。
 */
public interface NodeHandler {

    /** 节点类型字符串,与流程 JSON 里的 type 一致。 */
    String type();

    NodeSignal execute(NodeContext context);
}
