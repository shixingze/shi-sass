package com.shi.plugin.demo.controller;

import com.shi.plugin.demo.dto.GadgetCreateReq;
import com.shi.plugin.demo.dto.GadgetQuery;
import com.shi.plugin.demo.dto.GadgetResp;
import com.shi.plugin.demo.dto.GadgetUpdateReq;
import com.shi.plugin.demo.service.GadgetService;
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

/**
 * 示例业务接口。权限点由插件通过 {@code PluginMenuContributor} 声明,核心落库后这里直接用。
 *
 * <p>三个约定与核心模块完全一致,插件也必须遵守:
 * <ul>
 *   <li>入参出参只用 Req/Resp,不暴露 Entity(ArchUnit 规则会拦);</li>
 *   <li>写接口必须带 {@code @AuditLog},否则变更不可追溯;</li>
 *   <li>权限串形如 {@code plugin:demo:gadget:list},与菜单里的 permission 一字不差。</li>
 * </ul>
 */
@Validated
@RestController
@RequestMapping("/api/v1/plugin/demo")
public class GadgetController {

    private final GadgetService service;

    public GadgetController(GadgetService service) {
        this.service = service;
    }

    @GetMapping("/gadgets")
    @PreAuthorize("@ss.has('plugin:demo:gadget:list')")
    public R<PageResult<GadgetResp>> page(@Valid @ModelAttribute GadgetQuery query) {
        return R.ok(service.page(query));
    }

    @GetMapping("/gadgets/{id}")
    @PreAuthorize("@ss.has('plugin:demo:gadget:list')")
    public R<GadgetResp> detail(@PathVariable Long id) {
        return R.ok(service.detail(id));
    }

    @PostMapping("/gadgets")
    @PreAuthorize("@ss.has('plugin:demo:gadget:create')")
    @AuditLog(module = "示例插件", action = "新增示例", type = OpType.ADD,
            bizType = "plugin-gadget", bizId = "#result?.data?.id")
    public R<GadgetResp> create(@Valid @RequestBody GadgetCreateReq req) {
        return R.ok(service.create(req));
    }

    @PutMapping("/gadgets/{id}")
    @PreAuthorize("@ss.has('plugin:demo:gadget:update')")
    @AuditLog(module = "示例插件", action = "修改示例", type = OpType.UPDATE,
            bizType = "plugin-gadget", bizId = "#id")
    public R<GadgetResp> update(@PathVariable Long id, @Valid @RequestBody GadgetUpdateReq req) {
        return R.ok(service.update(id, req));
    }

    @DeleteMapping("/gadgets/{id}")
    @PreAuthorize("@ss.has('plugin:demo:gadget:delete')")
    @AuditLog(module = "示例插件", action = "删除示例", type = OpType.DELETE,
            bizType = "plugin-gadget", bizId = "#id")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok();
    }
}
