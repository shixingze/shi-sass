package com.shi.saas.module.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.shi.saas.framework.security.PermissionVersionService;
import com.shi.saas.framework.tenant.TenantContext;
import com.shi.saas.module.system.entity.SysRole;
import com.shi.saas.module.system.entity.SysTenant;
import com.shi.saas.module.system.mapper.PackageMenuMapper;
import com.shi.saas.module.system.mapper.RoleMenuMapper;
import com.shi.saas.module.system.mapper.SysRoleMapper;
import com.shi.saas.module.system.mapper.SysTenantMapper;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;

/**
 * 套餐与租户授权的同步。套餐是租户权限的上限,而内置的租户管理员角色(type=1,授权不可由租户修改)
 * 必须始终等于"套餐的全部菜单"——套餐增减菜单、租户换套餐之后,由这里统一维护:
 * <ul>
 *   <li>内置租户管理员角色的菜单整体替换为套餐当前的全部菜单;</li>
 *   <li>该租户其他角色里超出套餐的菜单被收回(否则套餐将来再次扩大时会悄悄复活);</li>
 *   <li>推进租户权限版本号,在线用户下次请求即按新授权鉴权。</li>
 * </ul>
 * 必须在调用方的事务内执行:授权表的修改与版本号推进(提交后才生效)同属一次变更。
 */
@Component
public class TenantAuthorizationSync {

    /** 内置租户管理员角色的编码(每个租户一个,创建租户时生成)。 */
    public static final String BUILTIN_ADMIN_ROLE_CODE = "tenant_admin";

    private final SysTenantMapper tenantMapper;
    private final SysRoleMapper roleMapper;
    private final RoleMenuMapper roleMenuMapper;
    private final PackageMenuMapper packageMenuMapper;
    private final PermissionVersionService versions;

    public TenantAuthorizationSync(SysTenantMapper tenantMapper, SysRoleMapper roleMapper,
                                   RoleMenuMapper roleMenuMapper, PackageMenuMapper packageMenuMapper,
                                   PermissionVersionService versions) {
        this.tenantMapper = tenantMapper;
        this.roleMapper = roleMapper;
        this.roleMenuMapper = roleMenuMapper;
        this.packageMenuMapper = packageMenuMapper;
        this.versions = versions;
    }

    /** 套餐的菜单发生变化:同步所有使用该套餐的租户,返回受影响的租户数。 */
    public int syncPackage(long packageId) {
        List<SysTenant> tenants = tenantMapper.selectList(
                new LambdaQueryWrapper<SysTenant>().eq(SysTenant::getPackageId, packageId));
        tenants.forEach(tenant -> syncTenant(tenant.getId(), packageId));
        return tenants.size();
    }

    /** 让租户的授权与套餐保持一致(packageId 显式传入:租户换套餐时,行里的套餐可能还没有更新)。 */
    public void syncTenant(long tenantId, long packageId) {
        List<Long> menuIds = packageMenuMapper.selectMenuIds(packageId);
        TenantContext.runAs(tenantId, () -> {
            roleMenuMapper.deleteOutsidePackage(packageId);
            SysRole admin = roleMapper.selectOne(new LambdaQueryWrapper<SysRole>()
                    .eq(SysRole::getCode, BUILTIN_ADMIN_ROLE_CODE).eq(SysRole::getType, SysRole.TYPE_BUILTIN));
            if (admin != null) {
                replaceMenus(tenantId, admin.getId(), menuIds);
            }
        });
        versions.bumpTenant(tenantId);
    }

    /** 整体替换某个角色的菜单。必须在该角色所属租户的上下文中调用。 */
    public void replaceMenus(long tenantId, long roleId, Collection<Long> menuIds) {
        roleMenuMapper.deleteByRoleId(roleId);
        if (!menuIds.isEmpty()) {
            roleMenuMapper.insertBatch(tenantId, roleId, menuIds);
        }
    }
}
