package com.shi.plugin.workflow.engine;

import com.shi.plugin.workflow.contract.FlowDefinition;
import com.shi.plugin.workflow.contract.FlowNode;
import com.shi.plugin.workflow.entity.WfInstance;

import java.util.Map;

/**
 * 扩展节点类型的执行上下文。
 *
 * <p>自定义节点(例如 httpCall、消息发送)实现 {@code NodeHandler} 并声明 type,引擎在遇到未知 type 时
 * 会从容器里取对应 Handler。Handler 自己负责副作用,只把"然后怎么办"用 {@link NodeSignal} 告诉引擎。
 */
public record NodeContext(WfInstance instance,
                          FlowNode node,
                          FlowDefinition definition,
                          Map<String, Object> variables,
                          Long tokenId,
                          Long operatorId,
                          String operatorName) {

    public NodeContext {
        variables = variables == null ? Map.of() : Map.copyOf(variables);
    }
}
