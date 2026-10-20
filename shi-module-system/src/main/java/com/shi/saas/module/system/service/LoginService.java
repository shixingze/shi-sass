package com.shi.saas.module.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.ShiException;
import com.shi.saas.framework.security.AuthorizationLoader;
import com.shi.saas.framework.security.ClientInfo;
import com.shi.saas.framework.security.LoginRateLimiter;
import com.shi.saas.framework.security.PermissionVersionService;
import com.shi.saas.framework.security.SecurityProperties;
import com.shi.saas.framework.security.SessionLoginSupport;
import com.shi.saas.framework.security.ShiPrincipal;
import com.shi.saas.framework.tenant.TenantContext;
import com.shi.saas.module.system.dto.LoginReq;
import com.shi.saas.module.system.dto.MeResp;
import com.shi.saas.module.system.entity.SysTenant;
import com.shi.saas.module.system.entity.SysUser;
import com.shi.saas.module.system.mapper.SysTenantMapper;
import com.shi.saas.module.system.policy.TenantPolicy;
import com.shi.saas.module.system.mapper.SysUserMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * 账号密码登录。
 * <p>安全要点:
 * <ul>
 *   <li>先限流(IP + 租户/账号两个维度),再查库;</li>
 *   <li>所有凭证类失败对外都是同一个错误(租户不存在、账号不存在、已停用、已锁定、密码错误无法区分),
 *       真实原因只写入登录日志;</li>
 *   <li>即使账号不存在也执行一次哈希比对,避免通过响应时间枚举账号;</li>
 *   <li>连续失败达到阈值后锁定账号一段时间。</li>
 * </ul>
 */
@Service
public class LoginService {

    private final SysTenantMapper tenantMapper;
    private final SysUserMapper userMapper;
    private final PasswordEncoder encoder;
    private final LoginRateLimiter limiter;
    private final SecurityProperties.Login rules;
    private final AuthorizationLoader authorizationLoader;
    private final SessionLoginSupport sessionSupport;
    private final LoginLogService loginLog;
    private final MeAssembler meAssembler;
    private final PermissionVersionService permissionVersions;
    private final String dummyHash;

    public LoginService(SysTenantMapper tenantMapper, SysUserMapper userMapper, PasswordEncoder encoder,
                        LoginRateLimiter limiter, SecurityProperties properties,
                        AuthorizationLoader authorizationLoader, SessionLoginSupport sessionSupport,
                        LoginLogService loginLog, MeAssembler meAssembler,
                        PermissionVersionService permissionVersions) {
        this.permissionVersions = permissionVersions;
        this.tenantMapper = tenantMapper;
        this.userMapper = userMapper;
        this.encoder = encoder;
        this.limiter = limiter;
        this.rules = properties.getLogin();
        this.authorizationLoader = authorizationLoader;
        this.sessionSupport = sessionSupport;
        this.loginLog = loginLog;
        this.meAssembler = meAssembler;
        this.dummyHash = encoder.encode("shi-dummy-" + UUID.randomUUID());
    }

    public MeResp login(LoginReq req, HttpServletRequest request, HttpServletResponse response) {
        ClientInfo client = ClientInfo.from(request);
        String tenantCode = req.tenantCode().trim();
        String username = req.username().trim();
        String accountKey = "login:acct:" + tenantCode.toLowerCase(Locale.ROOT) + ":" + username.toLowerCase(Locale.ROOT);

        boolean ipOk = limiter.tryAcquire("login:ip:" + client.ip(), rules.getIpLimit(), rules.getIpWindow());
        boolean accountOk = limiter.tryAcquire(accountKey, rules.getAccountLimit(), rules.getAccountWindow());
        if (!ipOk || !accountOk) {
            loginLog.record(0L, null, username, false, "RATE_LIMITED", client);
            throw new ShiException(CommonErrorCode.TOO_MANY_REQUESTS);
        }

        SysTenant tenant = tenantMapper.selectOne(new LambdaQueryWrapper<SysTenant>().eq(SysTenant::getCode, tenantCode));
        if (!TenantPolicy.usable(tenant)) {
            encoder.matches(req.password(), dummyHash);
            throw fail(0L, null, username, tenant == null ? "TENANT_NOT_FOUND" : "TENANT_DISABLED", client);
        }

        Supplier<MeResp> inTenant = () -> loginInTenant(tenant, username, req.password(), accountKey, client, request, response);
        return TenantContext.runAs(tenant.getId(), inTenant);
    }

    private MeResp loginInTenant(SysTenant tenant, String username, String password, String accountKey,
                                 ClientInfo client, HttpServletRequest request, HttpServletResponse response) {
        long tenantId = tenant.getId();
        SysUser user = userMapper.selectOne(new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, username));
        if (user == null) {
            encoder.matches(password, dummyHash);
            throw fail(tenantId, null, username, "BAD_CREDENTIALS", client);
        }

        // 无论账号状态如何都先做哈希比对,让各分支耗时接近
        boolean passwordMatches = encoder.matches(password, user.getPassword());
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);

        if (!Integer.valueOf(0).equals(user.getStatus())) {
            throw fail(tenantId, user.getId(), username, "DISABLED", client);
        }
        if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(now)) {
            throw fail(tenantId, user.getId(), username, "LOCKED", client);
        }
        if (!passwordMatches) {
            recordFailedAttempt(user, now);
            throw fail(tenantId, user.getId(), username, "BAD_CREDENTIALS", client);
        }

        if (encoder.upgradeEncoding(user.getPassword())) {
            userMapper.rehashPassword(user.getId(), encoder.encode(password));
        }
        userMapper.recordLoginSuccess(user.getId(), now, client.ip());
        limiter.reset(accountKey);

        // 先读权限版本再加载权限:加载期间若有角色变更,版本会领先于主体里记录的值,下一次请求就会重载
        String permVersion = permissionVersions.current(tenantId, user.getId());
        AuthorizationLoader.Snapshot authorization = authorizationLoader.load(tenantId, user.getId());
        ShiPrincipal principal = ShiPrincipal.ofUser(
                tenantId, user.getId(), user.getUsername(), user.getNickname(), user.getDeptId(),
                Integer.valueOf(1).equals(user.getMustChangePassword()),
                authorization.permissions(), authorization.dataScope()).withPermVersion(permVersion);

        loginLog.record(tenantId, user.getId(), username, true, null, client);
        sessionSupport.establish(principal, request, response);
        return meAssembler.assemble(principal, tenant);
    }

    private void recordFailedAttempt(SysUser user, LocalDateTime now) {
        userMapper.incrementFailedLogin(user.getId());
        SysUser fresh = userMapper.selectById(user.getId());
        if (fresh != null && fresh.getFailedLoginCount() != null
                && fresh.getFailedLoginCount() >= rules.getLockThreshold()) {
            userMapper.lockUntil(user.getId(), now.plus(rules.getLockDuration()));
        }
    }

    private ShiException fail(long tenantId, Long userId, String username, String reason, ClientInfo client) {
        loginLog.record(tenantId, userId, username, false, reason, client);
        return new ShiException(CommonErrorCode.LOGIN_FAILED);
    }
}
