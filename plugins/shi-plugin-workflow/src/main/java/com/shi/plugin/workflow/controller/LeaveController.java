package com.shi.plugin.workflow.controller;

import com.shi.plugin.workflow.demo.LeaveService;
import com.shi.plugin.workflow.dto.LeaveCreateReq;
import com.shi.plugin.workflow.dto.LeaveQuery;
import com.shi.plugin.workflow.dto.LeaveResp;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 请假单(业务绑定演示):建单即发起,本页面里就能看到流程并直接审批。 */
@Validated
@RestController
@RequestMapping("/api/v1/plugin/workflow/leaves")
public class LeaveController {

    private final LeaveService service;

    public LeaveController(LeaveService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("@ss.has('plugin:workflow:leave:list')")
    public R<PageResult<LeaveResp>> page(@Valid @ModelAttribute LeaveQuery query) {
        return R.ok(service.page(query));
    }

    @PostMapping
    @PreAuthorize("@ss.has('plugin:workflow:leave:create')")
    @AuditLog(module = "工作流", action = "新建请假单并发起流程", type = OpType.ADD,
            bizType = "workflow-leave", bizId = "#result?.data?.id")
    public R<LeaveResp> create(@Valid @RequestBody LeaveCreateReq req) {
        return R.ok(service.create(req));
    }

    @PostMapping("/{id}/withdraw")
    @PreAuthorize("@ss.has('plugin:workflow:leave:create')")
    @AuditLog(module = "工作流", action = "撤回请假单", type = OpType.UPDATE,
            bizType = "workflow-leave", bizId = "#id")
    public R<Void> withdraw(@PathVariable Long id, @RequestParam(required = false) String reason) {
        service.withdraw(id, reason);
        return R.ok();
    }
}
