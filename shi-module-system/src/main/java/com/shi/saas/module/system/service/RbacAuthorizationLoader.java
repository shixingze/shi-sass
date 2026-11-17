package com.shi.saas.module.system.service;

import com.shi.saas.framework.plugin.PluginRegistry;
import com.shi.saas.framework.security.AuthorizationLoader;
import com.shi.saas.framework.security.DataScopeGrant;
import com.shi.saas.framework.tenant.TenantContext;
import com.shi.saas.module.system.entity.SysTenant;
import com.shi.saas.module.system.mapper.RbacMapper;
import com.shi.saas.module.system.mapper.SysMenuMapper;
import com.shi.saas.module.system.mapper.SysTenantMapper;
import com.shi.saas.module.system.spi.PermissionContext;
import com.shi.saas.module.system.spi.PermissionContributor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * 登录时加载权限(架构文档第 7 节):
 * <ul>
 *   <li>功能权限 = 角色菜单 ∩ 租户套餐菜单;</li>
 *   <li>数据权限 = 各角色数据范围的并集,自定义范围合并其部门集合。</li>
 * </ul>
 * 结果保存在会话里;角色、套餐、用户角色变更会推进权限版本号,在线用户下次请求时由
 * {@code PermissionVersionFilter} 调用本加载器重载,无需重新登录。
 */
@Slf4j
@Component
public class RbacAuthorizationLoader implements AuthorizationLoader {

    /** 权限标识:字母数字下划线,以冒号分段,例如 contract:order:list。 */
    private static final Pattern PERMISSION = Pattern.compile("[A-Za-z0-9_.-]{1,32}(:[A-Za-z0-9_.-]{1,32}){1,4}");

    private final SysTenantMapper tenantMapper;
    private final RbacMapper rbacMapper;
    private final SysMenuMapper menuMapper;
    private final PluginRegistry pluginRegistry;
    private final ObjectProvider<PermissionContributor> contributors;

    public RbacAuthorizationLoader(SysTenantMapper tenantMapper, RbacMapper rbacMapper, SysMenuMapper menuMapper,
                                   PluginRegistry pluginRegistry,
                                   ObjectProvider<PermissionContributor> contributors) {
        this.tenantMapper = tenantMapper;
        this.rbacMapper = rbacMapper;
        this.menuMapper = menuMapper;
        this.pluginRegistry = pluginRegistry;
        this.contributors = contributors;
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
        removePermissionsOfClosedPlugins(permissions);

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
        contributePermissions(tenantId, userId, permissions);
        return new Snapshot(permissions, new DataScopeGrant(types, customDeptIds));
    }

    /**
     * 已卸载插件的权限点不计入快照。
     *
     * <p>为什么会残留:插件卸载只是删掉 jar,{@code sys_role_menu} / {@code sys_package_menu} 里的授权行还在。
     * 不处理的话,角色授权界面、权限诊断里会一直挂着点不开的权限点,用户也会看到对应的按钮。
     * 在读取时统一减掉,插件重装后自然恢复——不需要任何补偿 SQL。
     */
    private void removePermissionsOfClosedPlugins(Set<String> permissions) {
        if (permissions.isEmpty()) {
            return;
        }
        Set<String> closed = new HashSet<>(menuMapper.selectPermissionsOfClosedPlugins(pluginRegistry.enabled()));
        if (closed.isEmpty()) {
            return;
        }
        permissions.removeAll(closed);
        if (log.isDebugEnabled()) {
            log.debug("已下线插件的权限点被排除:{} 个", closed.size());
        }
    }

    /**
     * 让扩展点补充权限点。只接受形如 {@code module:resource:action} 的标识,
     * 长度与字符都受限——补充项会直接进 {@code @ss.has(...)} 的判断,不该出现空格、引号之类的怪东西。
     */
    private void contributePermissions(long tenantId, long userId, Set<String> permissions) {
        List<PermissionContributor> active = contributors.orderedStream().toList();
        if (active.isEmpty()) {
            return;
        }
        PermissionContext context = new PermissionContext(tenantId, userId, Set.copyOf(permissions));
        for (PermissionContributor contributor : active) {
            Set<String> extra = contributor.contribute(context);
            if (extra == null || extra.isEmpty()) {
                continue;
            }
            int accepted = 0;
            for (String permission : extra) {
                if (permission != null && PERMISSION.matcher(permission).matches() && permissions.add(permission)) {
                    accepted++;
                } else if (permission != null && !PERMISSION.matcher(permission).matches()) {
                    log.warn("扩展点返回了非法权限标识,已忽略 contributor={} permission={}",
                            contributor.getClass().getSimpleName(), permission);
                }
            }
            if (accepted > 0) {
                log.info("权限补充 tenant={} user={} contributor={} 新增={}", tenantId, userId,
                        contributor.getClass().getSimpleName(), accepted);
            }
        }
    }
}
