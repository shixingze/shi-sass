package com.shi.plugin.workflow.dto;

import java.util.List;
import java.util.Map;

/** 实例详情:流程快照 + 进度 + 任务 + 时间线 + 变量,前端据此渲染只读流程图和审批记录。 */
public record InstanceDetailResp(InstanceResp instance,
                                 String flowJson,
                                 List<NodeStateResp> nodeStates,
                                 List<TaskResp> tasks,
                                 List<OperationResp> operations,
                                 Map<String, Object> variables) {
}
