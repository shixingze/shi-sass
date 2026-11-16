package com.shi.saas.module.system.controller;

import com.shi.saas.common.api.PageResult;
import com.shi.saas.common.api.R;
import com.shi.saas.framework.audit.AuditLog;
import com.shi.saas.framework.audit.OpType;
import com.shi.saas.module.system.dto.menu.MenuNodeResp;
import com.shi.saas.module.system.dto.tenant.PackageBrief;
import com.shi.saas.module.system.dto.tenant.PackageCreateReq;
import com.shi.saas.module.system.dto.tenant.PackageDetailResp;
import com.shi.saas.module.system.dto.tenant.PackageQuery;
import com.shi.saas.module.system.dto.tenant.PackageResp;
import com.shi.saas.module.system.dto.tenant.PackageUpdateReq;
import com.shi.saas.module.system.service.TenantPackageService;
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

/** 租户套餐。整个功能只对平台租户开放(权限点之外,服务层再校验一次)。 */
@RestController
@RequestMapping("/api/v1/system/tenant-packages")
public class TenantPackageController {

    private final TenantPackageService service;

    public TenantPackageController(TenantPackageService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("@ss.has('system:tenant-package:list')")
    public R<PageResult<PackageResp>> page(@Valid @ModelAttribute PackageQuery query) {
        return R.ok(service.page(query));
    }

    /** 租户表单的套餐下拉框也要用,所以允许有租户列表或套餐列表权限的人读取。 */
    @GetMapping("/options")
    @PreAuthorize("@ss.hasAny('system:tenant:list', 'system:tenant-package:list')")
    public R<List<PackageBrief>> options() {
        return R.ok(service.options());
    }

    /** 套餐可选的菜单(启用且不含平台专属功能)。 */
    @GetMapping("/menu-options")
    @PreAuthorize("@ss.hasAny('system:tenant-package:create', 'system:tenant-package:update')")
    public R<List<MenuNodeResp>> menuOptions() {
        return R.ok(service.menuOptions());
    }

    @GetMapping("/{id}")
    @PreAuthorize("@ss.has('system:tenant-package:list')")
    public R<PackageDetailResp> get(@PathVariable Long id) {
        return R.ok(service.get(id));
    }

    @PostMapping
    @PreAuthorize("@ss.has('system:tenant-package:create')")
    @AuditLog(module = "租户套餐", action = "新增套餐", type = OpType.ADD, bizType = "tenant-package", bizId = "#result?.data?.pkg?.id")
    public R<PackageDetailResp> create(@Valid @RequestBody PackageCreateReq req) {
        return R.ok(service.create(req));
    }

    @PutMapping("/{id}")
    @PreAuthorize("@ss.has('system:tenant-package:update')")
    @AuditLog(module = "租户套餐", action = "修改套餐", type = OpType.UPDATE, bizType = "tenant-package", bizId = "#id")
    public R<PackageDetailResp> update(@PathVariable Long id, @Valid @RequestBody PackageUpdateReq req) {
        return R.ok(service.update(id, req));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("@ss.has('system:tenant-package:delete')")
    @AuditLog(module = "租户套餐", action = "删除套餐", type = OpType.DELETE, bizType = "tenant-package", bizId = "#id")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok();
    }
}
