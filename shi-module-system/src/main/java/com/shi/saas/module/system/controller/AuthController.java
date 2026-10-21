package com.shi.saas.module.system.controller;

import com.shi.saas.framework.audit.AuditLog;
import com.shi.saas.framework.audit.OpType;
import com.shi.saas.common.api.R;
import com.shi.saas.module.system.dto.ChangePasswordReq;
import com.shi.saas.module.system.dto.LoginReq;
import com.shi.saas.module.system.dto.MeResp;
import com.shi.saas.module.system.dto.TenantOptionResp;
import com.shi.saas.module.system.service.AuthService;
import com.shi.saas.module.system.service.LoginService;
import com.shi.saas.module.system.service.TenantService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 认证接口。除 login / csrf / tenants 外都需要已登录;CSRF 对所有写操作(含 login)生效。 */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final LoginService loginService;
    private final AuthService authService;
    private final TenantService tenantService;

    public AuthController(LoginService loginService, AuthService authService, TenantService tenantService) {
        this.loginService = loginService;
        this.authService = authService;
        this.tenantService = tenantService;
    }

    /** 无业务逻辑:CsrfCookieFilter 会在该请求上写入 XSRF-TOKEN Cookie,前端登录前先调用一次。 */
    @GetMapping("/csrf")
    public R<Void> csrf() {
        return R.ok();
    }

    /**
     * 登录页的租户下拉数据。未登录可访问(见安全配置),
     * 只返回启用租户的编码与名称,不暴露套餐、联系人等任何业务字段。
     */
    @GetMapping("/tenants")
    public R<List<TenantOptionResp>> tenants() {
        return R.ok(tenantService.loginOptions());
    }

    @PostMapping("/login")
    public R<MeResp> login(@Valid @RequestBody LoginReq req, HttpServletRequest request, HttpServletResponse response) {
        return R.ok(loginService.login(req, request, response));
    }

    @PostMapping("/logout")
    public R<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        authService.logout(request, response);
        return R.ok();
    }

    @GetMapping("/me")
    public R<MeResp> me() {
        return R.ok(authService.me());
    }

    @PostMapping("/password")
    @AuditLog(module = "账号", action = "修改密码", type = OpType.UPDATE, bizType = "user")
    public R<Void> changePassword(@Valid @RequestBody ChangePasswordReq req,
                                  HttpServletRequest request, HttpServletResponse response) {
        authService.changePassword(req, request, response);
        return R.ok();
    }
}
