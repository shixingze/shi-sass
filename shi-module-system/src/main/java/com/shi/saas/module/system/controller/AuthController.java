package com.shi.saas.module.system.controller;

import com.shi.saas.framework.audit.AuditLog;
import com.shi.saas.framework.audit.OpType;
import com.shi.saas.common.api.R;
import com.shi.saas.module.system.dto.auth.ChangePasswordReq;
import com.shi.saas.module.system.dto.file.FileContent;
import com.shi.saas.module.system.dto.file.FileResp;
import com.shi.saas.module.system.dto.auth.LoginReq;
import com.shi.saas.module.system.dto.auth.MeResp;
import com.shi.saas.module.system.dto.auth.ProfileResp;
import com.shi.saas.module.system.dto.auth.ProfileUpdateReq;
import com.shi.saas.module.system.dto.tenant.TenantOptionResp;
import com.shi.saas.module.system.service.AuthService;
import com.shi.saas.module.system.service.LoginService;
import com.shi.saas.module.system.service.TenantService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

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

    /** 个人资料:账号/租户/部门只读,邮箱与手机号脱敏。 */
    @GetMapping("/profile")
    public R<ProfileResp> profile() {
        return R.ok(authService.profile());
    }

    /**
     * 修改个人资料(昵称 / 邮箱 / 手机号)。只操作当前会话对应的账号,不需要用户管理权限;
     * 改部门、改角色、改状态不在自助范围内。
     */
    @PutMapping("/profile")
    @AuditLog(module = "账号", action = "修改个人资料", type = OpType.UPDATE,
            bizType = "user", bizId = "#result?.data?.userId")
    public R<ProfileResp> updateProfile(@Valid @RequestBody ProfileUpdateReq req,
                                        HttpServletRequest request, HttpServletResponse response) {
        return R.ok(authService.updateProfile(req, request, response));
    }

    /** 当前用户的头像。没有头像时 404,前端回退到昵称首字母。 */
    @GetMapping("/avatar")
    public ResponseEntity<Resource> avatar() {
        FileContent content = authService.openAvatar();
        FileResp meta = content.file();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(meta.contentType()))
                .contentLength(meta.sizeBytes())
                .header(HttpHeaders.CACHE_CONTROL, "private, max-age=300")
                .header("X-Content-Type-Options", "nosniff")
                .body(new InputStreamResource(content.content()));
    }

    /** 更换头像(图片,≤2MB)。前端调完重新拉 /auth/me 即可看到新头像。 */
    @PostMapping(value = "/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @AuditLog(module = "账号", action = "修改头像", type = OpType.UPDATE,
            bizType = "user", bizId = "#result?.data?.userId")
    public R<ProfileResp> changeAvatar(@RequestPart("file") MultipartFile file) {
        return R.ok(authService.changeAvatar(file));
    }

    /** 移除头像,回退到昵称首字母。 */
    @DeleteMapping("/avatar")
    @AuditLog(module = "账号", action = "移除头像", type = OpType.UPDATE,
            bizType = "user", bizId = "#result?.data?.userId")
    public R<ProfileResp> removeAvatar() {
        return R.ok(authService.removeAvatar());
    }

    @PostMapping("/password")
    @AuditLog(module = "账号", action = "修改密码", type = OpType.UPDATE, bizType = "user")
    public R<Void> changePassword(@Valid @RequestBody ChangePasswordReq req,
                                  HttpServletRequest request, HttpServletResponse response) {
        authService.changePassword(req, request, response);
        return R.ok();
    }
}
