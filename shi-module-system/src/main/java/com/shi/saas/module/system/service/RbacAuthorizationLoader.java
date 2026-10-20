package com.shi.saas.module.system.service;

import com.shi.saas.framework.security.AuthorizationLoader;
import com.shi.saas.framework.security.DataScopeGrant;
import com.shi.saas.framework.tenant.TenantContext;
import com.shi.saas.module.system.entity.SysTenant;
import com.shi.saas.module.system.mapper.RbacMapper;
import com.shi.saas.module.system.mapper.SysTenantMapper;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/**
 * 登录时加载权限(架构文档第 7 节):
 * <ul>
 *   <li>功能权限 = 角色菜单 ∩ 租户套餐菜单;</li>
 *   <li>数据权限 = 各角色数据范围的并集,自定义范围合并其部门集合。</li>
 * </ul>
 * 结果保存在会话里;角色、套餐、用户角色变更会推进权限版本号,在线用户下次请求时由
 * {@code PermissionVersionFilter} 调用本加载器重载,无需重新登录。
 */
@Component
public class RbacAuthorizationLoader implements AuthorizationLoader {

    private final SysTenantMapper tenantMapper;
    private final RbacMapper rbacMapper;

    public RbacAuthorizationLoader(SysTenantMapper tenantMapper, RbacMapper rbacMapper) {
        this.tenantMapper = tenantMapper;
        this.rbacMapper = rbacMapper;
    }

    @Override
    public Snapshot load(long tenantId, long userId) {
        Supplier<Snapshot> loading = () -> doLoad(tenantId, userId);
        return TenantContext.runAs(tenantId, loading);
    }

    private Snapshot doLoad(long tenantId, long userId) {
        SysTenant tenant = tenantMapper.selectById(tenantId);
        if (tenant == null || tenant.getPackageId() == null) {
            return Snapshot.EMPTY;
        }
        Set<String> permissions = new HashSet<>(rbacMapper.selectPermissions(userId, tenant.getPackageId()));

        List<RbacMapper.RoleScope> scopes = rbacMapper.selectRoleScopes(userId);
        Set<Integer> types = new HashSet<>();
        List<Long> customRoleIds = new java.util.ArrayList<>();
        for (RbacMapper.RoleScope scope : scopes) {
            if (scope.getDataScope() != null) {
                types.add(scope.getDataScope());
                if (scope.getDataScope() == DataScopeGrant.CUSTOM) {
                    customRoleIds.add(scope.getRoleId());
                }
            }
        }
        Set<Long> customDeptIds = customRoleIds.isEmpty()
                ? Set.of()
                : new HashSet<>(rbacMapper.selectCustomDeptIds(customRoleIds));
        return new Snapshot(permissions, new DataScopeGrant(types, customDeptIds));
    }
}
