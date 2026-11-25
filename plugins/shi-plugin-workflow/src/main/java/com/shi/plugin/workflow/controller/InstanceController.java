package com.shi.plugin.workflow.controller;

import com.shi.plugin.workflow.dto.InstanceDetailResp;
import com.shi.plugin.workflow.dto.InstanceQuery;
import com.shi.plugin.workflow.dto.InstanceResp;
import com.shi.plugin.workflow.dto.StartInstanceReq;
import com.shi.plugin.workflow.dto.WithdrawReq;
import com.shi.plugin.workflow.service.InstanceService;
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

/** 流程实例。 */
@Validated
@RestController
@RequestMapping("/api/v1/plugin/workflow/instances")
public class InstanceController {

    private final InstanceService service;

    public InstanceController(InstanceService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("@ss.has('plugin:workflow:instance:list')")
    public R<PageResult<InstanceResp>> page(@Valid @ModelAttribute InstanceQuery query) {
        return R.ok(service.page(query));
    }

    /**
     * 业务详情页内嵌面板用:按业务主键找实例。
     * 放在 {@code /{id}} 之前,避免 "by-biz" 被当成 id。
     */
    @GetMapping("/by-biz")
    @PreAuthorize("@ss.has('plugin:workflow:instance:list')")
    public R<InstanceDetailResp> byBiz(@RequestParam String bizType, @RequestParam String bizId) {
        return R.ok(service.byBiz(bizType, bizId));
    }

    @GetMapping("/{id}")
    @PreAuthorize("@ss.has('plugin:workflow:instance:list')")
    public R<InstanceDetailResp> detail(@PathVariable Long id) {
        return R.ok(service.detail(id));
    }

    @PostMapping
    @PreAuthorize("@ss.has('plugin:workflow:instance:start')")
    @AuditLog(module = "工作流", action = "发起流程", type = OpType.ADD,
            bizType = "workflow-instance", bizId = "#result?.data?.id")
    public R<InstanceResp> start(@Valid @RequestBody StartInstanceReq req) {
        return R.ok(service.start(req));
    }

    @PostMapping("/{id}/withdraw")
    @PreAuthorize("@ss.has('plugin:workflow:instance:withdraw')")
    @AuditLog(module = "工作流", action = "撤回流程", type = OpType.UPDATE,
            bizType = "workflow-instance", bizId = "#id")
    public R<Void> withdraw(@PathVariable Long id, @Valid @RequestBody WithdrawReq req) {
        service.withdraw(id, req.reason());
        return R.ok();
    }
}
