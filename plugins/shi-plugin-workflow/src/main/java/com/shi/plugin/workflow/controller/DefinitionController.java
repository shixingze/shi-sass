package com.shi.plugin.workflow.controller;

import com.shi.plugin.workflow.dto.DefinitionCreateReq;
import com.shi.plugin.workflow.dto.DefinitionDetailResp;
import com.shi.plugin.workflow.dto.DefinitionQuery;
import com.shi.plugin.workflow.dto.DefinitionResp;
import com.shi.plugin.workflow.dto.DefinitionSaveReq;
import com.shi.plugin.workflow.service.DefinitionService;
import com.shi.saas.common.api.PageResult;
import com.shi.saas.common.api.R;
import com.shi.saas.framework.audit.AuditLog;
import com.shi.saas.framework.audit.OpType;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 流程定义管理。权限点与 {@code WorkflowPluginMenus} 里的声明一字不差。 */
@Validated
@RestController
@RequestMapping("/api/v1/plugin/workflow/definitions")
public class DefinitionController {

    private final DefinitionService service;

    public DefinitionController(DefinitionService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("@ss.has('plugin:workflow:definition:list')")
    public R<PageResult<DefinitionResp>> page(@Valid @ModelAttribute DefinitionQuery query) {
        return R.ok(service.page(query));
    }

    /** 设计器下拉:可选的流程清单。 */
    @GetMapping("/options")
    @PreAuthorize("@ss.has('plugin:workflow:definition:list')")
    public R<List<DefinitionResp>> options() {
        return R.ok(service.options());
    }

    @GetMapping("/{id}")
    @PreAuthorize("@ss.has('plugin:workflow:definition:list')")
    public R<DefinitionDetailResp> detail(@PathVariable Long id) {
        return R.ok(service.detail(id));
    }

    @PostMapping
    @PreAuthorize("@ss.has('plugin:workflow:definition:create')")
    @AuditLog(module = "工作流", action = "新建流程定义", type = OpType.ADD,
            bizType = "workflow-definition", bizId = "#result?.data?.id")
    public R<DefinitionResp> create(@Valid @RequestBody DefinitionCreateReq req) {
        return R.ok(service.create(req));
    }

    @PutMapping("/{id}")
    @PreAuthorize("@ss.has('plugin:workflow:definition:update')")
    @AuditLog(module = "工作流", action = "保存流程草稿", type = OpType.UPDATE,
            bizType = "workflow-definition", bizId = "#id")
    public R<DefinitionResp> save(@PathVariable Long id, @Valid @RequestBody DefinitionSaveReq req) {
        return R.ok(service.save(id, req));
    }

    @PostMapping("/{id}/publish")
    @PreAuthorize("@ss.has('plugin:workflow:definition:publish')")
    @AuditLog(module = "工作流", action = "发布流程", type = OpType.UPDATE,
            bizType = "workflow-definition", bizId = "#id")
    public R<DefinitionResp> publish(@PathVariable Long id) {
        return R.ok(service.publish(id));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("@ss.has('plugin:workflow:definition:delete')")
    @AuditLog(module = "工作流", action = "删除流程定义", type = OpType.DELETE,
            bizType = "workflow-definition", bizId = "#id")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok();
    }
}
