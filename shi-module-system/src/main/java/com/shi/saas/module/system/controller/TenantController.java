package com.shi.saas.module.system.controller;

import com.shi.saas.common.api.PageResult;
import com.shi.saas.common.api.R;
import com.shi.saas.framework.audit.AuditLog;
import com.shi.saas.framework.audit.OpType;
import com.shi.saas.module.system.dto.user.ResetPasswordResp;
import com.shi.saas.module.system.dto.common.StatusReq;
import com.shi.saas.module.system.dto.tenant.TenantAdminResetReq;
import com.shi.saas.module.system.dto.tenant.TenantAdminResp;
import com.shi.saas.module.system.dto.tenant.TenantCreateReq;
import com.shi.saas.module.system.dto.tenant.TenantCreateResp;
import com.shi.saas.module.system.dto.tenant.TenantQuery;
import com.shi.saas.module.system.dto.tenant.TenantResp;
import com.shi.saas.module.system.dto.tenant.TenantUpdateReq;
import com.shi.saas.module.system.service.TenantService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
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

/** 租户管理。整个功能只对平台租户开放(权限点之外,服务层再校验一次)。 */
@RestController
@RequestMapping("/api/v1/system/tenants")
public class TenantController {

    private final TenantService service;

    public TenantController(TenantService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("@ss.has('system:tenant:list')")
    public R<PageResult<TenantResp>> page(@Valid @ModelAttribute TenantQuery query) {
        return R.ok(service.page(query));
    }

    @GetMapping("/{id}")
    @PreAuthorize("@ss.has('system:tenant:list')")
    public R<TenantResp> get(@PathVariable Long id) {
        return R.ok(service.get(id));
    }

    @PostMapping
    @PreAuthorize("@ss.has('system:tenant:create')")
    @AuditLog(module = "租户管理", action = "新增租户", type = OpType.ADD, bizType = "tenant", bizId = "#result?.data?.tenant?.id")
    public R<TenantCreateResp> create(@Valid @RequestBody TenantCreateReq req) {
        return R.ok(service.create(req));
    }

    @PutMapping("/{id}")
    @PreAuthorize("@ss.has('system:tenant:update')")
    @AuditLog(module = "租户管理", action = "修改租户", type = OpType.UPDATE, bizType = "tenant", bizId = "#id")
    public R<TenantResp> update(@PathVariable Long id, @Valid @RequestBody TenantUpdateReq req) {
        return R.ok(service.update(id, req));
    }

    @PutMapping("/{id}/status")
    @PreAuthorize("@ss.has('system:tenant:update')")
    @AuditLog(module = "租户管理", action = "启用/停用租户", type = OpType.UPDATE, bizType = "tenant", bizId = "#id")
    public R<TenantResp> setStatus(@PathVariable Long id, @Valid @RequestBody StatusReq req) {
        return R.ok(service.setStatus(id, req));
    }

    /** 租户的内置管理员列表,供"重置管理员密码"选人;与重置共用权限点。 */
    @GetMapping("/{id}/admins")
    @PreAuthorize("@ss.has('system:tenant:reset-admin-password')")
    public R<List<TenantAdminResp>> admins(@PathVariable Long id) {
        return R.ok(service.admins(id));
    }

    @PostMapping("/{id}/reset-admin-password")
    @PreAuthorize("@ss.has('system:tenant:reset-admin-password')")
    @AuditLog(module = "租户管理", action = "重置租户管理员密码", type = OpType.UPDATE, bizType = "tenant", bizId = "#id")
    public R<ResetPasswordResp> resetAdminPassword(@PathVariable Long id, @Valid @RequestBody TenantAdminResetReq req) {
        return R.ok(service.resetAdminPassword(id, req));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("@ss.has('system:tenant:delete')")
    @AuditLog(module = "租户管理", action = "删除租户", type = OpType.DELETE, bizType = "tenant", bizId = "#id")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok();
    }
}
