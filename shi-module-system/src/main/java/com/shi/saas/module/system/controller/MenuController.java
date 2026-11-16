package com.shi.saas.module.system.controller;

import com.shi.saas.common.api.R;
import com.shi.saas.framework.audit.AuditLog;
import com.shi.saas.framework.audit.OpType;
import com.shi.saas.module.system.dto.menu.MenuCreateReq;
import com.shi.saas.module.system.dto.menu.MenuResp;
import com.shi.saas.module.system.dto.menu.MenuUpdateReq;
import com.shi.saas.module.system.service.MenuService;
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

/** 菜单与权限点目录。整个功能只对平台租户开放(权限点之外,服务层再校验一次)。 */
@RestController
@RequestMapping("/api/v1/system/menus")
public class MenuController {

    private final MenuService service;

    public MenuController(MenuService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("@ss.has('system:menu:list')")
    public R<List<MenuResp>> list() {
        return R.ok(service.list());
    }

    @GetMapping("/{id}")
    @PreAuthorize("@ss.has('system:menu:list')")
    public R<MenuResp> get(@PathVariable Long id) {
        return R.ok(service.get(id));
    }

    @PostMapping
    @PreAuthorize("@ss.has('system:menu:create')")
    @AuditLog(module = "菜单管理", action = "新增菜单", type = OpType.ADD, bizType = "menu", bizId = "#result?.data?.id")
    public R<MenuResp> create(@Valid @RequestBody MenuCreateReq req) {
        return R.ok(service.create(req));
    }

    @PutMapping("/{id}")
    @PreAuthorize("@ss.has('system:menu:update')")
    @AuditLog(module = "菜单管理", action = "修改菜单", type = OpType.UPDATE, bizType = "menu", bizId = "#id")
    public R<MenuResp> update(@PathVariable Long id, @Valid @RequestBody MenuUpdateReq req) {
        return R.ok(service.update(id, req));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("@ss.has('system:menu:delete')")
    @AuditLog(module = "菜单管理", action = "删除菜单", type = OpType.DELETE, bizType = "menu", bizId = "#id")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok();
    }
}
