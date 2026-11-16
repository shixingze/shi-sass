package com.shi.saas.module.system.controller;

import com.shi.saas.framework.audit.AuditLog;
import com.shi.saas.framework.audit.OpType;
import com.shi.saas.common.api.R;
import com.shi.saas.module.system.dto.dept.DeptCreateReq;
import com.shi.saas.module.system.dto.dept.DeptResp;
import com.shi.saas.module.system.dto.dept.DeptUpdateReq;
import com.shi.saas.module.system.service.DeptService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 部门接口。每个方法都声明所需权限;没有 @PreAuthorize 的 /api 接口会被
 * {@code EndpointSecurityVerifier} 在 CI 里判为违规。
 */
@RestController
@RequestMapping("/api/v1/system/depts")
public class DeptController {

    private final DeptService service;

    public DeptController(DeptService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("@ss.has('system:dept:list')")
    public R<List<DeptResp>> list() {
        return R.ok(service.list());
    }

    @GetMapping("/{id}")
    @PreAuthorize("@ss.has('system:dept:list')")
    public R<DeptResp> get(@PathVariable Long id) {
        return R.ok(service.get(id));
    }

    @PostMapping
    @PreAuthorize("@ss.has('system:dept:create')")
    @AuditLog(module = "部门管理", action = "新增部门", type = OpType.ADD, bizType = "dept", bizId = "#result?.data?.id")
    public R<DeptResp> create(@Valid @RequestBody DeptCreateReq req) {
        return R.ok(service.create(req));
    }

    @PutMapping("/{id}")
    @PreAuthorize("@ss.has('system:dept:update')")
    @AuditLog(module = "部门管理", action = "修改部门", type = OpType.UPDATE, bizType = "dept", bizId = "#id")
    public R<DeptResp> update(@PathVariable Long id, @Valid @RequestBody DeptUpdateReq req) {
        return R.ok(service.update(id, req));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("@ss.has('system:dept:delete')")
    @AuditLog(module = "部门管理", action = "删除部门", type = OpType.DELETE, bizType = "dept", bizId = "#id")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok();
    }
}
