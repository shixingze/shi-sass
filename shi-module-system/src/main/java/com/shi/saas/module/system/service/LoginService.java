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
import com.shi.saas.module.system.dto.auth.LoginReq;
import com.shi.saas.module.system.dto.auth.MeResp;
import com.shi.saas.module.system.entity.SysTenant;
import com.shi.saas.module.system.entity.SysUser;
import com.shi.saas.module.system.mapper.SysTenantMapper;
import com.shi.saas.module.system.policy.TenantPolicy;
import com.shi.saas.module.system.mapper.SysUserMapper;
import com.shi.saas.module.system.spi.LoginAttempt;
import com.shi.saas.module.system.spi.LoginAuthenticator;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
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
@Slf4j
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
    private final ObjectProvider<LoginAuthenticator> authenticators;
    private final String dummyHash;

    public LoginService(SysTenantMapper tenantMapper, SysUserMapper userMapper, PasswordEncoder encoder,
                        LoginRateLimiter limiter, SecurityProperties properties,
                        AuthorizationLoader authorizationLoader, SessionLoginSupport sessionSupport,
                        LoginLogService loginLog, MeAssembler meAssembler,
                        PermissionVersionService permissionVersions,
                        ObjectProvider<LoginAuthenticator> authenticators) {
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
        this.authenticators = authenticators;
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

        // 无论账号状态如何都先做哈希比对,让各分支耗时接近(账号不存在时用假哈希)
        boolean passwordMatches = false;
        if (user == null) {
            encoder.matches(password, dummyHash);
        } else {
            passwordMatches = encoder.matches(password, user.getPassword());
        }

        // 密码不对(或账号不存在)时才询问扩展登录方式:扩展点只能"补充",不能让错误密码通过
        boolean externalMatch = false;
        if (!passwordMatches) {
            SysUser external = authenticateExternally(tenant, username, password, request);
            if (external != null) {
                user = external;
                externalMatch = true;
            }
        }

        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (user == null) {
            throw fail(tenantId, null, username, "BAD_CREDENTIALS", client);
        }
        if (!Integer.valueOf(0).equals(user.getStatus())) {
            throw fail(tenantId, user.getId(), username, "DISABLED", client);
        }
        if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(now)) {
            throw fail(tenantId, user.getId(), username, "LOCKED", client);
        }
        if (!passwordMatches && !externalMatch) {
            recordFailedAttempt(user, now);
            throw fail(tenantId, user.getId(), username, "BAD_CREDENTIALS", client);
        }

        // 只有密码登录才有"哈希需要升级"这回事
        if (passwordMatches && encoder.upgradeEncoding(user.getPassword())) {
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

        // 登录日志只存失败原因,成功一律为 null;外部登录方式的信息记在应用日志里
        if (externalMatch) {
            log.info("外部登录方式通过 tenant={} username={}", tenantId, user.getUsername());
        }
        loginLog.record(tenantId, user.getId(), user.getUsername(), true, null, client);
        sessionSupport.establish(principal, request, response);
        return meAssembler.assemble(principal, tenant);
    }

    /**
     * 依次询问扩展登录方式。返回对应的本地用户;都不通过时返回 null。
     * 扩展方返回的登录名同样要落回库里的用户,并继续走停用、锁定校验。
     */
    private SysUser authenticateExternally(SysTenant tenant, String username, String password,
                                           HttpServletRequest request) {
        List<LoginAuthenticator> candidates = authenticators.orderedStream().toList();
        if (candidates.isEmpty()) {
            return null;
        }
        LoginAttempt attempt = new LoginAttempt(tenant.getId(), tenant.getCode(), username, password, request);
        for (LoginAuthenticator authenticator : candidates) {
            Optional<String> mapped;
            try {
                mapped = authenticator.authenticate(attempt);
            } catch (RuntimeException e) {
                log.warn("扩展登录方式执行失败 authenticator={}", authenticator.getClass().getSimpleName(), e);
                continue;
            }
            if (mapped == null || mapped.isEmpty() || mapped.get().isBlank()) {
                continue;
            }
            SysUser user = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                    .eq(SysUser::getUsername, mapped.get().trim()));
            if (user == null) {
                log.warn("扩展登录方式给出的登录名不存在 authenticator={} username={}",
                        authenticator.getClass().getSimpleName(), mapped.get());
                continue;
            }
            return user;
        }
        return null;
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
