package com.shi.plugin.workflow.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.shi.plugin.workflow.convert.WorkflowConvert;
import com.shi.plugin.workflow.dto.CompleteTaskReq;
import com.shi.plugin.workflow.dto.TaskQuery;
import com.shi.plugin.workflow.dto.TaskResp;
import com.shi.plugin.workflow.engine.WorkflowEngine;
import com.shi.plugin.workflow.engine.WorkflowStatus;
import com.shi.plugin.workflow.entity.WfInstance;
import com.shi.plugin.workflow.entity.WfTask;
import com.shi.plugin.workflow.mapper.WfInstanceMapper;
import com.shi.plugin.workflow.mapper.WfTaskMapper;
import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.PageResult;
import com.shi.saas.common.api.ShiException;
import com.shi.saas.common.util.Like;
import com.shi.saas.framework.security.CurrentUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 待办 / 已办 / 办理。
 *
 * <p>"业务模块也能处理流程"在这里体现为:办理只有一个接口,待办中心、业务详情页面内嵌面板、
 * 业务自己的按钮都调它;不存在"必须去流程中心才能审"的限制。
 */
@Service
public class TaskService {

    private final WfTaskMapper taskMapper;
    private final WfInstanceMapper instanceMapper;
    private final WorkflowEngine engine;
    private final WorkflowConvert convert;

    public TaskService(WfTaskMapper taskMapper, WfInstanceMapper instanceMapper,
                       WorkflowEngine engine, WorkflowConvert convert) {
        this.taskMapper = taskMapper;
        this.instanceMapper = instanceMapper;
        this.engine = engine;
        this.convert = convert;
    }

    public PageResult<TaskResp> page(TaskQuery query) {
        Long me = CurrentUser.userId().orElseThrow(() -> new ShiException(CommonErrorCode.UNAUTHORIZED));
        String keyword = Like.escape(query.keyword());
        boolean done = "done".equals(query.scope());
        LambdaQueryWrapper<WfTask> wrapper = new LambdaQueryWrapper<>();
        if (done) {
            wrapper.in(WfTask::getStatus, WorkflowStatus.TASK_COMPLETED, WorkflowStatus.TASK_REJECTED)
                    .eq(WfTask::getCompletedBy, me);
        } else {
            wrapper.eq(WfTask::getStatus, WorkflowStatus.TASK_PENDING)
                    .and(w -> w.eq(WfTask::getAssigneeId, me).or().isNull(WfTask::getAssigneeId));
        }
        wrapper.and(keyword != null, w -> w.like(WfTask::getTaskName, keyword)
                        .or().like(WfTask::getNodeName, keyword))
                .orderByDesc(WfTask::getCreatedAt);
        int current = query.page() == null || query.page() < 1 ? 1 : query.page();
        int size = query.size() == null || query.size() < 1 ? 10 : Math.min(query.size(), 100);
        Page<WfTask> page = taskMapper.selectPage(Page.of(current, size), wrapper);
        return new PageResult<>(convert.toTaskList(page.getRecords(), instanceMapper::selectById),
                page.getTotal(), page.getCurrent(), page.getSize());
    }

    /** 办理任务:指定办理人必须是自己;候选人池任务由当前有权限的人领取并办理。 */
    @Transactional
    public void complete(Long taskId, CompleteTaskReq req) {
        WfTask task = taskMapper.selectById(taskId);
        if (task == null) {
            throw new ShiException(CommonErrorCode.NOT_FOUND, "任务不存在");
        }
        Long me = CurrentUser.userId().orElseThrow(() -> new ShiException(CommonErrorCode.UNAUTHORIZED));
        if (task.getAssigneeId() != null && !task.getAssigneeId().equals(me)) {
            throw new ShiException(CommonErrorCode.FORBIDDEN, "这条任务不是指派给你的");
        }
        task.setClaimedAt(task.getClaimedAt() == null ? java.time.LocalDateTime.now(java.time.ZoneOffset.UTC)
                : task.getClaimedAt());
        engine.completeTask(task, req.outcome(), req.comment(), req.variables());
    }

    /** 某条流程的全部任务(实例详情里用)。 */
    public List<TaskResp> ofInstance(Long instanceId) {
        WfInstance instance = instanceMapper.selectById(instanceId);
        return convert.toTaskList(engine.tasks(instanceId), id -> instance);
    }
}
