package com.shi.saas.module.system.controller;

import com.shi.saas.framework.audit.AuditLog;
import com.shi.saas.framework.audit.OpType;
import com.shi.saas.common.api.PageResult;
import com.shi.saas.common.api.R;
import com.shi.saas.module.system.dto.menu.MenuNodeResp;
import com.shi.saas.module.system.dto.role.RoleBrief;
import com.shi.saas.module.system.dto.role.RoleCreateReq;
import com.shi.saas.module.system.dto.role.RoleDataScopeReq;
import com.shi.saas.module.system.dto.role.RoleDetailResp;
import com.shi.saas.module.system.dto.role.RoleMenusReq;
import com.shi.saas.module.system.dto.role.RoleQuery;
import com.shi.saas.module.system.dto.role.RoleResp;
import com.shi.saas.module.system.dto.role.RoleUpdateReq;
import com.shi.saas.module.system.service.RoleService;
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

/** 角色管理与菜单授权。 */
@RestController
@RequestMapping("/api/v1/system/roles")
public class RoleController {

    private final RoleService service;

    public RoleController(RoleService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("@ss.has('system:role:list')")
    public R<PageResult<RoleResp>> page(@Valid @ModelAttribute RoleQuery query) {
        return R.ok(service.page(query));
    }

    /** 用户管理的"分配角色"下拉框也要用,所以允许有用户列表或角色列表权限的人读取。 */
    @GetMapping("/options")
    @PreAuthorize("@ss.hasAny('system:role:list', 'system:user:list')")
    public R<List<RoleBrief>> options() {
        return R.ok(service.options());
    }

    @GetMapping("/assignable-menus")
    @PreAuthorize("@ss.has('system:role:assign-menu')")
    public R<List<MenuNodeResp>> assignableMenus() {
        return R.ok(service.assignableMenus());
    }

    @GetMapping("/{id}")
    @PreAuthorize("@ss.has('system:role:list')")
    public R<RoleDetailResp> get(@PathVariable Long id) {
        return R.ok(service.get(id));
    }

    @PostMapping
    @PreAuthorize("@ss.has('system:role:create')")
    @AuditLog(module = "角色管理", action = "新增角色", type = OpType.ADD, bizType = "role", bizId = "#result?.data?.id")
    public R<RoleResp> create(@Valid @RequestBody RoleCreateReq req) {
        return R.ok(service.create(req));
    }

    @PutMapping("/{id}")
    @PreAuthorize("@ss.has('system:role:update')")
    @AuditLog(module = "角色管理", action = "修改角色", type = OpType.UPDATE, bizType = "role", bizId = "#id")
    public R<RoleResp> update(@PathVariable Long id, @Valid @RequestBody RoleUpdateReq req) {
        return R.ok(service.update(id, req));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("@ss.has('system:role:delete')")
    @AuditLog(module = "角色管理", action = "删除角色", type = OpType.DELETE, bizType = "role", bizId = "#id")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok();
    }

    @PutMapping("/{id}/menus")
    @PreAuthorize("@ss.has('system:role:assign-menu')")
    @AuditLog(module = "角色管理", action = "分配菜单权限", type = OpType.UPDATE, bizType = "role", bizId = "#id")
    public R<RoleDetailResp> assignMenus(@PathVariable Long id, @Valid @RequestBody RoleMenusReq req) {
        return R.ok(service.assignMenus(id, req.menuIds()));
    }

    @PutMapping("/{id}/data-scope")
    @PreAuthorize("@ss.has('system:role:assign-menu')")
    @AuditLog(module = "角色管理", action = "设置数据范围", type = OpType.UPDATE, bizType = "role", bizId = "#id")
    public R<RoleDetailResp> assignDataScope(@PathVariable Long id, @Valid @RequestBody RoleDataScopeReq req) {
        return R.ok(service.assignDataScope(id, req));
    }
}
