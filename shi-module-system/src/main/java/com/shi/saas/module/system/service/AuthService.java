package com.shi.saas.module.system.service;

import com.shi.saas.framework.audit.AuditContext;
import com.shi.saas.framework.audit.FieldChange;
import com.shi.saas.module.system.policy.PasswordPolicy;
import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.ShiException;
import com.shi.saas.framework.security.CurrentUser;
import com.shi.saas.framework.security.LoginRateLimiter;
import com.shi.saas.framework.security.SessionLoginSupport;
import com.shi.saas.framework.security.ShiPrincipal;
import com.shi.saas.module.system.dto.ChangePasswordReq;
import com.shi.saas.module.system.dto.MeResp;
import com.shi.saas.module.system.entity.SysUser;
import com.shi.saas.module.system.mapper.SysUserMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

/** 已登录用户的账号操作:查看自己、改密、登出。 */
@Service
public class AuthService {

    private static final int PASSWORD_ATTEMPTS = 5;
    private static final Duration PASSWORD_WINDOW = Duration.ofMinutes(15);

    private final SysUserMapper userMapper;
    private final PasswordEncoder encoder;
    private final PasswordPolicy policy;
    private final LoginRateLimiter limiter;
    private final SessionLoginSupport sessionSupport;
    private final MeAssembler meAssembler;

    public AuthService(SysUserMapper userMapper, PasswordEncoder encoder, PasswordPolicy policy,
                       LoginRateLimiter limiter, SessionLoginSupport sessionSupport, MeAssembler meAssembler) {
        this.userMapper = userMapper;
        this.encoder = encoder;
        this.policy = policy;
        this.limiter = limiter;
        this.sessionSupport = sessionSupport;
        this.meAssembler = meAssembler;
    }

    public MeResp me() {
        return meAssembler.assemble(requirePrincipal());
    }

    public void logout(HttpServletRequest request, HttpServletResponse response) {
        sessionSupport.logout(request, response);
    }

    /**
     * 修改密码。成功后:踢出该用户的其他所有会话,当前会话换新 ID 并清除"必须改密"标记。
     * 校验原密码的次数同样受限流保护,防止拿到会话的人借此爆破原密码。
     */
    public void changePassword(ChangePasswordReq req, HttpServletRequest request, HttpServletResponse response) {
        ShiPrincipal principal = requirePrincipal();
        String limitKey = "pwd:" + principal.getName();
        if (!limiter.tryAcquire(limitKey, PASSWORD_ATTEMPTS, PASSWORD_WINDOW)) {
            throw new ShiException(CommonErrorCode.TOO_MANY_REQUESTS);
        }

        SysUser user = userMapper.selectById(principal.userId());
        if (user == null || !Integer.valueOf(0).equals(user.getStatus())) {
            throw new ShiException(CommonErrorCode.UNAUTHORIZED);
        }
        if (!encoder.matches(req.oldPassword(), user.getPassword())) {
            // 不用 LOGIN_FAILED(401):前端会把 401 当作"已登出"
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "原密码错误");
        }
        policy.validate(req.newPassword(), principal.username());
        if (encoder.matches(req.newPassword(), user.getPassword())) {
            throw new ShiException(CommonErrorCode.WEAK_PASSWORD, "新密码不能与原密码相同");
        }

        userMapper.updatePassword(user.getId(), encoder.encode(req.newPassword()), LocalDateTime.now(ZoneOffset.UTC));
        limiter.reset(limitKey);
        AuditContext.bizId(user.getId());
        AuditContext.changes(java.util.List.of(FieldChange.restricted("password", "密码")));

        // 顺序:先按当前会话 ID 踢掉其他会话,再刷新(刷新会换 Session ID)
        sessionSupport.kickOthers(principal, request.getSession().getId());
        sessionSupport.refresh(principal.withMustChangePassword(false), request, response);
    }

    private static ShiPrincipal requirePrincipal() {
        return CurrentUser.principal().orElseThrow(() -> new ShiException(CommonErrorCode.UNAUTHORIZED));
    }
}
