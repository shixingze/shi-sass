package com.shi.saas.module.system.service;

import com.shi.saas.framework.security.AuthorizationLoader;
import com.shi.saas.framework.security.PrincipalRefresher;
import com.shi.saas.framework.security.ShiPrincipal;
import com.shi.saas.framework.tenant.TenantContext;
import com.shi.saas.module.system.entity.SysUser;
import com.shi.saas.module.system.mapper.SysTenantMapper;
import com.shi.saas.module.system.mapper.SysUserMapper;
import com.shi.saas.module.system.policy.TenantPolicy;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * 权限版本变化时重建登录主体:重新读取用户(昵称、部门)和授权。
 * 账号已被停用或删除、或所在租户已停用/过期/删除时返回空,调用方会立即结束会话——这是踢人之外的第二道保险。
 */
@Component
public class UserPrincipalRefresher implements PrincipalRefresher {

    private final SysUserMapper userMapper;
    private final SysTenantMapper tenantMapper;
    private final AuthorizationLoader loader;

    public UserPrincipalRefresher(SysUserMapper userMapper, SysTenantMapper tenantMapper, AuthorizationLoader loader) {
        this.userMapper = userMapper;
        this.tenantMapper = tenantMapper;
        this.loader = loader;
    }

    @Override
    public Optional<ShiPrincipal> refresh(ShiPrincipal current) {
        return TenantContext.runAs(current.tenantId(), () -> {
            if (!TenantPolicy.usable(tenantMapper.selectById(current.tenantId()))) {
                return Optional.<ShiPrincipal>empty();
            }
            SysUser user = userMapper.selectById(current.userId());
            if (user == null || !Integer.valueOf(0).equals(user.getStatus())) {
                return Optional.<ShiPrincipal>empty();
            }
            AuthorizationLoader.Snapshot snapshot = loader.load(current.tenantId(), current.userId());
            return Optional.of(current.refreshed(user.getNickname(), user.getDeptId(),
                    snapshot.permissions(), snapshot.dataScope()));
        });
    }
}
