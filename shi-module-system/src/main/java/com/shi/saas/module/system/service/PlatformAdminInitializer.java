package com.shi.saas.module.system.service;

import com.shi.saas.framework.tenant.TenantContext;
import com.shi.saas.module.system.policy.PasswordPolicy;
import com.shi.saas.module.system.policy.PlatformGuard;
import com.shi.saas.module.system.entity.SysTenant;
import com.shi.saas.module.system.entity.SysUser;
import com.shi.saas.module.system.mapper.SysTenantMapper;
import com.shi.saas.module.system.mapper.SysUserMapper;
import com.shi.saas.module.system.mapper.UserRoleMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

/**
 * 首次启动时创建平台管理员(迁移脚本里不放任何默认密码)。
 * <ul>
 *   <li>用户名取自 {@code SHI_INIT_ADMIN_USERNAME},默认 admin;</li>
 *   <li>密码取自 {@code SHI_INIT_ADMIN_PASSWORD};未提供则生成随机密码,只在日志里输出这一次;</li>
 *   <li>无论哪种来源,首次登录都强制修改密码。</li>
 * </ul>
 * 多实例同时启动时,唯一索引保证只会创建一个。
 */
@Slf4j
@Component
public class PlatformAdminInitializer implements ApplicationRunner {

    static final long PLATFORM_TENANT_ID = PlatformGuard.PLATFORM_TENANT_ID;
    static final long PLATFORM_ROOT_DEPT_ID = 100L;
    static final long TENANT_ADMIN_ROLE_ID = 1L;

    private final SysTenantMapper tenantMapper;
    private final SysUserMapper userMapper;
    private final UserRoleMapper userRoleMapper;
    private final PasswordEncoder encoder;
    private final PasswordPolicy policy;
    private final String username;
    private final String configuredPassword;

    public PlatformAdminInitializer(SysTenantMapper tenantMapper, SysUserMapper userMapper,
                                    UserRoleMapper userRoleMapper, PasswordEncoder encoder, PasswordPolicy policy,
                                    @Value("${SHI_INIT_ADMIN_USERNAME:${shi.init-admin.username:admin}}") String username,
                                    @Value("${SHI_INIT_ADMIN_PASSWORD:${shi.init-admin.password:}}") String configuredPassword) {
        this.tenantMapper = tenantMapper;
        this.userMapper = userMapper;
        this.userRoleMapper = userRoleMapper;
        this.encoder = encoder;
        this.policy = policy;
        this.username = username;
        this.configuredPassword = configuredPassword;
    }

    @Override
    public void run(ApplicationArguments args) {
        SysTenant platform = tenantMapper.selectById(PLATFORM_TENANT_ID);
        if (platform == null) {
            log.warn("未找到平台租户(id={}),跳过初始管理员创建", PLATFORM_TENANT_ID);
            return;
        }
        TenantContext.runAs(PLATFORM_TENANT_ID, this::createIfAbsent);
    }

    private void createIfAbsent() {
        if (userMapper.selectCount(null) > 0) {
            return;
        }
        boolean generated = configuredPassword == null || configuredPassword.isBlank();
        String password = generated ? policy.generate(username) : configuredPassword;
        try {
            policy.validate(password, username);
        } catch (RuntimeException e) {
            throw new IllegalStateException("SHI_INIT_ADMIN_PASSWORD 不符合密码策略:" + e.getMessage(), e);
        }

        SysUser admin = new SysUser();
        admin.setUsername(username);
        admin.setPassword(encoder.encode(password));
        admin.setNickname("平台管理员");
        admin.setDeptId(PLATFORM_ROOT_DEPT_ID);
        admin.setStatus(0);
        admin.setMustChangePassword(1);
        admin.setPasswordChangedAt(LocalDateTime.now(ZoneOffset.UTC));
        admin.setFailedLoginCount(0);
        try {
            userMapper.insert(admin);
        } catch (DuplicateKeyException e) {
            log.info("其他实例已创建平台管理员,跳过");
            return;
        }
        userRoleMapper.insert(PLATFORM_TENANT_ID, admin.getId(), TENANT_ADMIN_ROLE_ID);

        if (generated) {
            log.warn("""

                    ==================================================================
                      平台管理员已创建(这是唯一一次显示初始密码,请立即保存)
                        租户编码: platform
                        用户名:   {}
                        初始密码: {}
                      首次登录必须修改密码。
                    ==================================================================""", username, password);
        } else {
            log.warn("平台管理员 {} 已创建,密码来自 SHI_INIT_ADMIN_PASSWORD,首次登录必须修改", username);
        }
    }
}
