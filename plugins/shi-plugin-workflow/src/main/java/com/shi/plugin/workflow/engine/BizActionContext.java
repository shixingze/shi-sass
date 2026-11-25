package com.shi.plugin.workflow.engine;

import java.util.Map;
import java.util.Set;

/**
 * 业务回调的入参。业务方只需要关心这一个对象,不需要认识引擎的任何内部类。
 *
 * @param instanceId   流程实例 id
 * @param taskId       任务 id(节点级回调时有值)
 * @param nodeId       节点 id
 * @param nodeName     节点名称
 * @param action       onEnter / onComplete / onReject / onWithdraw
 * @param bizType      业务类型
 * @param bizId        业务主键
 * @param businessKey  业务单号
 * @param variables    流程变量(只读视图)
 * @param operatorId   操作人 id
 * @param operatorName 操作人姓名
 * @param comment      办理意见
 */
public record BizActionContext(Long instanceId,
                               Long taskId,
                               String nodeId,
                               String nodeName,
                               String action,
                               String bizType,
                               String bizId,
                               String businessKey,
                               Map<String, Object> variables,
                               Long operatorId,
                               String operatorName,
                               String comment) {

    public BizActionContext {
        variables = variables == null ? Map.of() : Map.copyOf(variables);
    }

    /** 业务方声明自己关心哪些节点动作(仅用于文档/日志,引擎不强制)。 */
    public Set<String> supportedActions() {
        return Set.of("onEnter", "onComplete", "onReject", "onWithdraw");
    }
}
