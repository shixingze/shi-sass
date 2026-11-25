package com.shi.plugin.workflow.api;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.shi.plugin.workflow.engine.WorkflowEngine;
import com.shi.plugin.workflow.engine.WorkflowStatus;
import com.shi.plugin.workflow.entity.WfBinding;
import com.shi.plugin.workflow.entity.WfInstance;
import com.shi.plugin.workflow.entity.WfTask;
import com.shi.plugin.workflow.mapper.WfBindingMapper;
import com.shi.plugin.workflow.mapper.WfInstanceMapper;
import com.shi.plugin.workflow.mapper.WfTaskMapper;
import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.ShiException;
import com.shi.saas.framework.security.CurrentUser;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 业务模块唯一应该依赖的流程门面。
 *
 * <p>为什么要有它:业务代码直接调引擎(或直接调 Flowable 的 RuntimeService)是最常见的坑——
 * 换引擎、升版本时整条业务线都要改。把入口收成一个门面之后,业务方只需要认识这四个方法,
 * 引擎内部怎么变都跟它无关。
 *
 * <p>典型用法(业务 Service 的同一个事务里):
 * <pre>{@code
 * WfDemoLeave leave = ...;              // 1. 保存业务单据
 * facade.start(new StartCommand("leave_approval", "LEAVE-" + id, "leave", id.toString(), vars));
 * }</pre>
 * 任何一步失败,单据与流程一起回滚,不会留下"单据在、流程没起"的孤儿。
 */
@Component
public class WorkflowFacade {

    private final WorkflowEngine engine;
    private final WfInstanceMapper instanceMapper;
    private final WfTaskMapper taskMapper;
    private final WfBindingMapper bindingMapper;

    public WorkflowFacade(WorkflowEngine engine, WfInstanceMapper instanceMapper,
                          WfTaskMapper taskMapper, WfBindingMapper bindingMapper) {
        this.engine = engine;
        this.instanceMapper = instanceMapper;
        this.taskMapper = taskMapper;
        this.bindingMapper = bindingMapper;
    }

    /** 发起流程,返回实例 id。 */
    public Long start(StartCommand command) {
        WfInstance instance = engine.start(command.defKey(), command.businessKey(),
                command.bizType(), command.bizId(), command.variables());
        return instance.getId();
    }

    /** 办理任务(业务页面里直接审批也走它)。 */
    public void complete(Long taskId, String outcome, String comment, Map<String, Object> variables) {
        WfTask task = taskMapper.selectById(taskId);
        if (task == null) {
            throw new ShiException(CommonErrorCode.NOT_FOUND, "任务不存在");
        }
        engine.completeTask(task, outcome, comment, variables);
    }

    /** 撤回流程。 */
    public void withdraw(Long instanceId, String reason) {
        WfInstance instance = instanceMapper.selectById(instanceId);
        if (instance == null) {
            throw new ShiException(CommonErrorCode.NOT_FOUND, "流程实例不存在");
        }
        engine.withdraw(instance, reason);
    }

    public Optional<Long> findInstanceId(String bizType, String bizId) {
        WfBinding binding = bindingMapper.selectOne(new LambdaQueryWrapper<WfBinding>()
                .eq(WfBinding::getBizType, bizType)
                .eq(WfBinding::getBizId, bizId));
        return binding == null ? Optional.empty() : Optional.of(binding.getInstanceId());
    }

    public String instanceStatus(Long instanceId) {
        WfInstance instance = instanceMapper.selectById(instanceId);
        return instance == null ? null : instance.getStatus();
    }

    /** 当前登录人能看到待办(含候选人池任务)。 */
    public List<WorkflowTask> todoOfCurrentUser() {
        Long me = CurrentUser.userId().orElse(null);
        if (me == null) {
            return List.of();
        }
        List<WfTask> tasks = taskMapper.selectList(new LambdaQueryWrapper<WfTask>()
                .eq(WfTask::getStatus, WorkflowStatus.TASK_PENDING)
                .and(w -> w.eq(WfTask::getAssigneeId, me).or().isNull(WfTask::getAssigneeId))
                .orderByDesc(WfTask::getCreatedAt));
        return tasks.stream().map(task -> {
            WfInstance instance = instanceMapper.selectById(task.getInstanceId());
            return new WorkflowTask(task.getId(), task.getInstanceId(), task.getNodeName(),
                    instance == null ? null : instance.getBusinessKey(),
                    instance == null ? null : instance.getBizType(),
                    instance == null ? null : instance.getBizId(),
                    task.getCreatedAt());
        }).toList();
    }
}
