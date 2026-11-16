package com.shi.saas.module.system.service;

import com.shi.saas.framework.security.ShiPrincipal;
import com.shi.saas.module.system.dto.auth.MeResp;
import com.shi.saas.module.system.entity.SysTenant;
import com.shi.saas.module.system.entity.SysUser;
import com.shi.saas.module.system.mapper.SysTenantMapper;
import com.shi.saas.module.system.mapper.SysUserMapper;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class MeAssembler {

    private final SysTenantMapper tenantMapper;
    private final SysUserMapper userMapper;
    private final NavMenuService navMenus;

    public MeAssembler(SysTenantMapper tenantMapper, SysUserMapper userMapper, NavMenuService navMenus) {
        this.tenantMapper = tenantMapper;
        this.userMapper = userMapper;
        this.navMenus = navMenus;
    }

    public MeResp assemble(ShiPrincipal principal) {
        return assemble(principal, tenantMapper.selectById(principal.tenantId()));
    }

    public MeResp assemble(ShiPrincipal principal, SysTenant tenant) {
        // 头像不在会话主体里(会话只放鉴权所需信息),每次 /me 读一次当前值,改头像后刷新即可生效
        SysUser user = userMapper.selectById(principal.userId());
        return new MeResp(
                principal.userId(),
                principal.username(),
                principal.nickname(),
                user == null ? null : user.getAvatar(),
                principal.tenantId(),
                tenant == null ? null : tenant.getCode(),
                tenant == null ? null : tenant.getName(),
                principal.deptId(),
                principal.mustChangePassword(),
                List.copyOf(principal.permissions().stream().sorted().toList()),
                navMenus.tree(principal.permissions()));
    }
}
