package com.shi.plugin.workflow.controller;

import com.shi.plugin.workflow.dto.CompleteTaskReq;
import com.shi.plugin.workflow.dto.TaskQuery;
import com.shi.plugin.workflow.dto.TaskResp;
import com.shi.plugin.workflow.service.TaskService;
import com.shi.saas.common.api.PageResult;
import com.shi.saas.common.api.R;
import com.shi.saas.framework.audit.AuditLog;
import com.shi.saas.framework.audit.OpType;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 待办 / 已办 / 办理。
 *
 * <p>这是"业务模块也能处理流程"的统一入口:待办中心用它,业务页面里的内嵌面板也用它。
 */
@Validated
@RestController
@RequestMapping("/api/v1/plugin/workflow/tasks")
public class TaskController {

    private final TaskService service;

    public TaskController(TaskService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("@ss.has('plugin:workflow:task:todo')")
    public R<PageResult<TaskResp>> page(@Valid @ModelAttribute TaskQuery query) {
        return R.ok(service.page(query));
    }

    @PostMapping("/{id}/complete")
    @PreAuthorize("@ss.has('plugin:workflow:task:complete')")
    @AuditLog(module = "工作流", action = "办理任务", type = OpType.UPDATE,
            bizType = "workflow-task", bizId = "#id")
    public R<Void> complete(@PathVariable Long id, @Valid @RequestBody CompleteTaskReq req) {
        service.complete(id, req);
        return R.ok();
    }
}
