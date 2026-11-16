package com.shi.saas.module.system.controller;

import com.shi.saas.framework.dataclass.UnmaskContext;
import com.shi.saas.module.system.dto.user.UserSensitiveResp;
import com.shi.saas.framework.audit.AuditLog;
import com.shi.saas.framework.audit.OpType;
import com.shi.saas.common.api.PageResult;
import com.shi.saas.common.api.R;
import com.shi.saas.module.system.dto.user.ForceLogoutResp;
import com.shi.saas.module.system.dto.user.ResetPasswordReq;
import com.shi.saas.module.system.dto.user.ResetPasswordResp;
import com.shi.saas.module.system.dto.common.StatusReq;
import com.shi.saas.module.system.dto.user.UserCreateReq;
import com.shi.saas.module.system.dto.user.UserQuery;
import com.shi.saas.module.system.dto.user.UserResp;
import com.shi.saas.module.system.dto.user.UserRolesReq;
import com.shi.saas.module.system.dto.user.UserUpdateReq;
import com.shi.saas.module.system.service.UserService;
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

/** 用户管理。每个接口声明所需权限;业务层还会校验数据范围与"不能越权管理/授权"。 */
@RestController
@RequestMapping("/api/v1/system/users")
public class UserController {

    private final UserService service;

    public UserController(UserService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("@ss.has('system:user:list')")
    public R<PageResult<UserResp>> page(@Valid @ModelAttribute UserQuery query) {
        return R.ok(service.page(query));
    }

    @GetMapping("/{id}")
    @PreAuthorize("@ss.has('system:user:list')")
    public R<UserResp> get(@PathVariable Long id) {
        return R.ok(service.get(id));
    }

    /**
     * 查看联系方式明文:列表与详情里的邮箱、手机号始终是脱敏值,要看明文必须走这个接口。
     * 需要 data:unmask,并且每次调用都会写审计(谁、何时、查看了哪个用户)。
     */
    @GetMapping("/{id}/sensitive")
    @PreAuthorize("@ss.has('data:unmask')")
    @AuditLog(module = "用户管理", action = "查看敏感信息", type = OpType.OTHER, bizType = "user", bizId = "#id")
    public R<UserSensitiveResp> sensitive(@PathVariable Long id) {
        UserSensitiveResp resp = service.sensitive(id);
        UnmaskContext.allow();
        return R.ok(resp);
    }

    @PostMapping
    @PreAuthorize("@ss.has('system:user:create')")
    @AuditLog(module = "用户管理", action = "新增用户", type = OpType.ADD, bizType = "user", bizId = "#result?.data?.id")
    public R<UserResp> create(@Valid @RequestBody UserCreateReq req) {
        return R.ok(service.create(req));
    }

    @PutMapping("/{id}")
    @PreAuthorize("@ss.has('system:user:update')")
    @AuditLog(module = "用户管理", action = "修改用户", type = OpType.UPDATE, bizType = "user", bizId = "#id")
    public R<UserResp> update(@PathVariable Long id, @Valid @RequestBody UserUpdateReq req) {
        return R.ok(service.update(id, req));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("@ss.has('system:user:delete')")
    @AuditLog(module = "用户管理", action = "删除用户", type = OpType.DELETE, bizType = "user", bizId = "#id")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok();
    }

    @PutMapping("/{id}/status")
    @PreAuthorize("@ss.has('system:user:status')")
    @AuditLog(module = "用户管理", action = "启用/停用用户", type = OpType.UPDATE, bizType = "user", bizId = "#id")
    public R<UserResp> setStatus(@PathVariable Long id, @Valid @RequestBody StatusReq req) {
        return R.ok(service.setStatus(id, req.status()));
    }

    @PostMapping("/{id}/reset-password")
    @PreAuthorize("@ss.has('system:user:reset-password')")
    @AuditLog(module = "用户管理", action = "重置密码", type = OpType.UPDATE, bizType = "user", bizId = "#id")
    public R<ResetPasswordResp> resetPassword(@PathVariable Long id, @Valid @RequestBody(required = false) ResetPasswordReq req) {
        return R.ok(service.resetPassword(id, req == null ? new ResetPasswordReq(null) : req));
    }

    @PostMapping("/{id}/unlock")
    @PreAuthorize("@ss.has('system:user:update')")
    @AuditLog(module = "用户管理", action = "解锁用户", type = OpType.UPDATE, bizType = "user", bizId = "#id")
    public R<Void> unlock(@PathVariable Long id) {
        service.unlock(id);
        return R.ok();
    }

    @PutMapping("/{id}/roles")
    @PreAuthorize("@ss.has('system:user:assign-role')")
    @AuditLog(module = "用户管理", action = "分配角色", type = OpType.UPDATE, bizType = "user", bizId = "#id")
    public R<UserResp> assignRoles(@PathVariable Long id, @Valid @RequestBody UserRolesReq req) {
        return R.ok(service.assignRoles(id, req.roleIds()));
    }

    @PostMapping("/{id}/force-logout")
    @PreAuthorize("@ss.has('system:user:force-logout')")
    @AuditLog(module = "用户管理", action = "强制下线", type = OpType.OTHER, bizType = "user", bizId = "#id")
    public R<ForceLogoutResp> forceLogout(@PathVariable Long id) {
        return R.ok(service.forceLogout(id));
    }
}
