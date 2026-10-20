package com.shi.saas.module.system.policy;

import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.ShiException;
import com.shi.saas.framework.security.AuthorizationLoader;
import com.shi.saas.framework.security.CurrentUser;
import com.shi.saas.framework.security.DataScopeGrant;
import com.shi.saas.framework.security.ShiPrincipal;
import com.shi.saas.module.system.entity.SysRole;
import com.shi.saas.module.system.entity.SysTenant;
import com.shi.saas.module.system.mapper.RbacMapper;
import com.shi.saas.module.system.mapper.RoleDeptMapper;
import com.shi.saas.module.system.mapper.SysDeptMapper;
import com.shi.saas.module.system.mapper.SysTenantMapper;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * 防越权提权的统一校验。管理类接口本身需要权限点,但"有权管理用户/角色"不等于"可以授予任何权限":
 * <ul>
 *   <li><b>不能授予自己没有的权限</b>:给角色分配菜单、给用户分配角色,涉及的权限点必须是操作者自己权限的子集;</li>
 *   <li><b>不能授予比自己更宽的数据范围</b>;</li>
 *   <li><b>不能管理权限高于自己的用户</b>:否则可以重置高权限用户的密码再登录,等于提权;</li>
 *   <li>授权还受租户套餐约束(套餐是上限),见 {@link #requireWithinPackage}。</li>
 * </ul>
 * 所有违规一律返回 403,消息说明原因。
 */
@Component
public class GrantGuard {

    private final SysTenantMapper tenantMapper;
    private final RbacMapper rbacMapper;
    private final RoleDeptMapper roleDeptMapper;
    private final SysDeptMapper deptMapper;
    private final AuthorizationLoader authorizationLoader;

    public GrantGuard(SysTenantMapper tenantMapper, RbacMapper rbacMapper, RoleDeptMapper roleDeptMapper,
                      SysDeptMapper deptMapper, AuthorizationLoader authorizationLoader) {
        this.tenantMapper = tenantMapper;
        this.rbacMapper = rbacMapper;
        this.roleDeptMapper = roleDeptMapper;
        this.deptMapper = deptMapper;
        this.authorizationLoader = authorizationLoader;
    }

    /** 当前租户的套餐 ID。 */
    public Long currentPackageId() {
        SysTenant tenant = tenantMapper.selectById(CurrentUser.require().tenantId());
        if (tenant == null || tenant.getPackageId() == null) {
            throw new ShiException(CommonErrorCode.FORBIDDEN, "租户没有可用的套餐");
        }
        return tenant.getPackageId();
    }

    /** 要授予的权限点必须是操作者自己权限的子集。 */
    public void requirePermissionsCovered(Collection<String> wanted, String subject) {
        Set<String> own = CurrentUser.require().permissions();
        Set<String> beyond = wanted.stream().filter(p -> !own.contains(p)).collect(Collectors.toCollection(TreeSet::new));
        if (!beyond.isEmpty()) {
            throw new ShiException(CommonErrorCode.FORBIDDEN, subject + "包含你自己没有的权限:" + String.join("、", beyond));
        }
    }

    /**
     * 数据范围不能比操作者更宽。比较规则按"覆盖关系"而不是数值大小:
     * 全部 ⊃ 本部门及以下 ⊃ 仅本部门 ⊃ 仅本人;自定义部门必须全部落在操作者可见的部门内。
     */
    public void requireScopeCovered(Collection<Integer> types, Collection<Long> customDeptIds, String subject) {
        DataScopeGrant own = CurrentUser.require().dataScope();
        if (own.all()) {
            return;
        }
        for (Integer type : types) {
            boolean covered = switch (type) {
                case DataScopeGrant.ALL -> false;
                case DataScopeGrant.DEPT_AND_CHILDREN -> own.types().contains(DataScopeGrant.DEPT_AND_CHILDREN);
                case DataScopeGrant.DEPT_ONLY -> own.types().contains(DataScopeGrant.DEPT_AND_CHILDREN)
                        || own.types().contains(DataScopeGrant.DEPT_ONLY);
                case DataScopeGrant.SELF_ONLY -> true;
                case DataScopeGrant.CUSTOM -> customCovered(customDeptIds);
                default -> false;
            };
            if (!covered) {
                throw new ShiException(CommonErrorCode.FORBIDDEN, subject + "的数据范围超出了你自己的数据范围");
            }
        }
    }

    /** 自定义范围里的部门都必须在操作者可见的部门内(部门列表本身受数据范围约束)。 */
    private boolean customCovered(Collection<Long> deptIds) {
        if (deptIds.isEmpty()) {
            return true;
        }
        Set<Long> visible = deptMapper.selectVisible().stream().map(d -> d.getId()).collect(Collectors.toSet());
        return visible.containsAll(deptIds);
    }

    /** 角色能带来的权限点与数据范围都不能超出操作者:既用于"分配这个角色",也用于"修改这个角色"。 */
    public void requireRoleWithinOperator(SysRole role) {
        Long packageId = currentPackageId();
        List<String> permissions = rbacMapper.selectRolePermissions(role.getId(), packageId);
        requirePermissionsCovered(permissions, "角色「" + role.getName() + "」");
        List<Long> deptIds = role.getDataScope() != null && role.getDataScope() == DataScopeGrant.CUSTOM
                ? roleDeptMapper.selectDeptIds(role.getId()) : List.of();
        requireScopeCovered(role.getDataScope() == null ? List.of() : List.of(role.getDataScope()), deptIds,
                "角色「" + role.getName() + "」");
    }

    /** 目标用户的权限与数据范围不能高于操作者,否则不能管理该用户(重置密码、停用、改角色等)。 */
    public void requireUserManageable(Long targetUserId) {
        ShiPrincipal operator = CurrentUser.require();
        AuthorizationLoader.Snapshot target = authorizationLoader.load(operator.tenantId(), targetUserId);
        requirePermissionsCovered(target.permissions(), "该用户");
        requireScopeCovered(target.dataScope().types(), target.dataScope().customDeptIds(), "该用户");
    }

    /** 菜单必须在租户套餐范围内(套餐是授权上限)。 */
    public void requireWithinPackage(Collection<Long> menuIds, Collection<Long> packageMenuIds) {
        Set<Long> allowed = new HashSet<>(packageMenuIds);
        Set<Long> outside = menuIds.stream().filter(id -> !allowed.contains(id)).collect(Collectors.toCollection(TreeSet::new));
        if (!outside.isEmpty()) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "包含租户套餐之外的菜单:" + outside);
        }
    }
}
