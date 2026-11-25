package com.shi.plugin.workflow.convert;

import com.shi.plugin.workflow.dto.DefinitionResp;
import com.shi.plugin.workflow.dto.InstanceResp;
import com.shi.plugin.workflow.dto.LeaveResp;
import com.shi.plugin.workflow.dto.OperationResp;
import com.shi.plugin.workflow.dto.TaskResp;
import com.shi.plugin.workflow.entity.WfDefinition;
import com.shi.plugin.workflow.entity.WfDemoLeave;
import com.shi.plugin.workflow.entity.WfInstance;
import com.shi.plugin.workflow.entity.WfOperation;
import com.shi.plugin.workflow.entity.WfTask;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 对象转换。
 *
 * <p>本插件用手写转换而不是 MapStruct:Resp 里有一半字段来自关联对象(实例名、单号),
 * 手写更直观,也避免"目标字段漏映射直接编译失败"在跨表拼装场景里帮不上忙。
 */
@Component
public class WorkflowConvert {

    public DefinitionResp toResp(WfDefinition entity) {
        if (entity == null) {
            return null;
        }
        return new DefinitionResp(entity.getId(), entity.getDefKey(), entity.getName(),
                entity.getCategory(), entity.getStatus(), entity.getLatestVersion(),
                entity.getPublishedVersion(), entity.getRemark(), entity.getUpdatedAt());
    }

    public List<DefinitionResp> toDefinitionList(List<WfDefinition> list) {
        return list.stream().map(this::toResp).toList();
    }

    public InstanceResp toResp(WfInstance entity) {
        if (entity == null) {
            return null;
        }
        return new InstanceResp(entity.getId(), entity.getDefKey(), entity.getDefName(),
                entity.getDefVersion(), entity.getBusinessKey(), entity.getBizType(), entity.getBizId(),
                entity.getStatus(), entity.getStarterName(), entity.getStartedAt(),
                entity.getEndedAt(), entity.getCurrentNodes());
    }

    public List<InstanceResp> toInstanceList(List<WfInstance> list) {
        return list.stream().map(this::toResp).toList();
    }

    public TaskResp toResp(WfTask task, WfInstance instance) {
        return new TaskResp(task.getId(), task.getInstanceId(), task.getNodeId(), task.getNodeName(),
                task.getTaskName(), task.getAssigneeId(), task.getAssigneeName(), task.getAssigneeExpr(),
                task.getFormKey(), task.getStatus(), task.getOutcome(), task.getCommentText(),
                task.getDueAt(), task.getCreatedAt(), task.getCompletedAt(), task.getCompletedName(),
                instance == null ? null : instance.getDefName(),
                instance == null ? null : instance.getBusinessKey(),
                instance == null ? null : instance.getBizType(),
                instance == null ? null : instance.getBizId(),
                instance == null ? null : instance.getStatus());
    }

    public List<TaskResp> toTaskList(List<WfTask> tasks, java.util.function.Function<Long, WfInstance> loader) {
        return tasks.stream().map(task -> toResp(task, loader.apply(task.getInstanceId()))).toList();
    }

    public OperationResp toResp(WfOperation operation) {
        return new OperationResp(operation.getAction(), operation.getNodeName(),
                operation.getOperatorName(), operation.getCommentText(), operation.getCreatedAt());
    }

    public List<OperationResp> toOperationList(List<WfOperation> list) {
        return list.stream().map(this::toResp).toList();
    }

    public LeaveResp toResp(WfDemoLeave leave, Long instanceId, String instanceStatus) {
        return new LeaveResp(leave.getId(), leave.getTitle(), leave.getDays(), leave.getReason(),
                leave.getStatus(), leave.getApplicantName(), leave.getCreatedAt(), instanceId, instanceStatus);
    }
}
