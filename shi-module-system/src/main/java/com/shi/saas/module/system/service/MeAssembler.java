package com.shi.saas.module.system.service;

import com.shi.saas.framework.security.ShiPrincipal;
import com.shi.saas.module.system.dto.MeResp;
import com.shi.saas.module.system.entity.SysTenant;
import com.shi.saas.module.system.mapper.SysTenantMapper;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class MeAssembler {

    private final SysTenantMapper tenantMapper;
    private final NavMenuService navMenus;

    public MeAssembler(SysTenantMapper tenantMapper, NavMenuService navMenus) {
        this.tenantMapper = tenantMapper;
        this.navMenus = navMenus;
    }

    public MeResp assemble(ShiPrincipal principal) {
        SysTenant tenant = tenantMapper.selectById(principal.tenantId());
        return new MeResp(
                principal.userId(),
                principal.username(),
                principal.nickname(),
                principal.tenantId(),
                tenant == null ? null : tenant.getCode(),
                tenant == null ? null : tenant.getName(),
                principal.deptId(),
                principal.mustChangePassword(),
                principal.permissions().stream().sorted().toList(),
                navMenus.tree(principal.permissions()));
    }

    public MeResp assemble(ShiPrincipal principal, SysTenant tenant) {
        return new MeResp(
                principal.userId(),
                principal.username(),
                principal.nickname(),
                principal.tenantId(),
                tenant.getCode(),
                tenant.getName(),
                principal.deptId(),
                principal.mustChangePassword(),
                List.copyOf(principal.permissions().stream().sorted().toList()),
                navMenus.tree(principal.permissions()));
    }
}
