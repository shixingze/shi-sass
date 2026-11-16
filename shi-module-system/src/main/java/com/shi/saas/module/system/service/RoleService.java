package com.shi.saas.module.system.service;

import com.shi.saas.framework.audit.AuditDiff;
import com.shi.saas.framework.audit.AuditContext;
import com.shi.saas.module.system.policy.GrantGuard;
import com.shi.saas.common.util.Like;
import com.shi.saas.framework.security.CurrentUser;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.PageResult;
import com.shi.saas.common.api.ShiException;
import com.shi.saas.framework.security.DataScopeGrant;
import com.shi.saas.framework.security.PermissionVersionService;
import com.shi.saas.module.system.convert.RoleConvert;
import com.shi.saas.module.system.dto.menu.MenuNodeResp;
import com.shi.saas.module.system.dto.role.RoleBrief;
import com.shi.saas.module.system.dto.role.RoleCreateReq;
import com.shi.saas.module.system.dto.role.RoleDataScopeReq;
import com.shi.saas.module.system.dto.role.RoleDetailResp;
import com.shi.saas.module.system.dto.role.RoleQuery;
import com.shi.saas.module.system.dto.role.RoleResp;
import com.shi.saas.module.system.dto.role.RoleUpdateReq;
import com.shi.saas.module.system.entity.SysDept;
import com.shi.saas.module.system.entity.SysMenu;
import com.shi.saas.module.system.entity.SysRole;
import com.shi.saas.module.system.mapper.PackageMenuMapper;
import com.shi.saas.module.system.mapper.SysDeptMapper;
import com.shi.saas.module.system.mapper.RoleDeptMapper;
import com.shi.saas.module.system.mapper.RoleMenuMapper;
import com.shi.saas.module.system.mapper.SysMenuMapper;
import com.shi.saas.module.system.mapper.SysRoleMapper;
import com.shi.saas.module.system.mapper.UserRoleMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 角色管理与菜单授权。
 * <ul>
 *   <li>授权 = 角色菜单,但生效权限还要与租户套餐求交集;分配菜单时直接拒绝套餐之外的菜单,不留"看似分配了却不生效"的残留;</li>
 *   <li>不能授予自己没有的权限、不能设置比自己更宽的数据范围、不能修改权限高于自己的角色({@link GrantGuard});</li>
 *   <li>内置角色(type=1)的授权与数据范围不可修改,不可停用、不可删除,避免把自己锁在门外;</li>
 *   <li>任何影响权限的变更,在事务提交后推进租户权限版本号,在线用户下次请求即按新权限鉴权。</li>
 * </ul>
 */
@Service
public class RoleService {

    private final SysRoleMapper roleMapper;
    private final SysMenuMapper menuMapper;
    private final RoleMenuMapper roleMenuMapper;
    private final RoleDeptMapper roleDeptMapper;
    private final UserRoleMapper userRoleMapper;
    private final PackageMenuMapper packageMenuMapper;
    private final SysDeptMapper deptMapper;
    private final GrantGuard guard;
    private final PermissionVersionService versions;
    private final RoleConvert convert;

    public RoleService(SysRoleMapper roleMapper, SysMenuMapper menuMapper, RoleMenuMapper roleMenuMapper,
                       RoleDeptMapper roleDeptMapper, UserRoleMapper userRoleMapper,
                       PackageMenuMapper packageMenuMapper, SysDeptMapper deptMapper, GrantGuard guard,
                       PermissionVersionService versions, RoleConvert convert) {
        this.deptMapper = deptMapper;
        this.roleMapper = roleMapper;
        this.menuMapper = menuMapper;
        this.roleMenuMapper = roleMenuMapper;
        this.roleDeptMapper = roleDeptMapper;
        this.userRoleMapper = userRoleMapper;
        this.packageMenuMapper = packageMenuMapper;
        this.guard = guard;
        this.versions = versions;
        this.convert = convert;
    }

    // ------------------------------------------------------------------ 查询

    public PageResult<RoleResp> page(RoleQuery query) {
        String keyword = Like.escape(query.keyword());
        LambdaQueryWrapper<SysRole> wrapper = new LambdaQueryWrapper<SysRole>()
                .and(keyword != null, w -> w.like(SysRole::getName, keyword).or().like(SysRole::getCode, keyword))
                .eq(query.status() != null, SysRole::getStatus, query.status())
                .orderByAsc(SysRole::getSort).orderByAsc(SysRole::getId);
        Page<SysRole> page = roleMapper.selectPage(Page.of(query.page(), query.size()), wrapper);
        return new PageResult<>(convert.toRespList(page.getRecords()), page.getTotal(), page.getCurrent(), page.getSize());
    }

    /** 启用的角色,用于用户分配角色的下拉框。 */
    public List<RoleBrief> options() {
        return roleMapper.selectList(new LambdaQueryWrapper<SysRole>()
                        .eq(SysRole::getStatus, 0).orderByAsc(SysRole::getSort).orderByAsc(SysRole::getId))
                .stream().map(convert::toBrief).toList();
    }

    public RoleDetailResp get(Long id) {
        SysRole role = require(id);
        return new RoleDetailResp(convert.toResp(role), roleMenuMapper.selectMenuIds(id), roleDeptMapper.selectDeptIds(id));
    }

    /**
     * 当前操作者可以授予的菜单:租户套餐内、启用、且权限点没有超出操作者自己的权限(目录没有权限点,总是可选)。
     * 超出范围的菜单根本不展示,前端不会提供"选了也会被拒绝"的选项。
     */
    public List<MenuNodeResp> assignableMenus() {
        Set<Long> inPackage = new LinkedHashSet<>(packageMenuMapper.selectMenuIds(guard.currentPackageId()));
        if (inPackage.isEmpty()) {
            return List.of();
        }
        Set<String> own = CurrentUser.require().permissions();
        return menuMapper.selectList(new LambdaQueryWrapper<SysMenu>()
                        .in(SysMenu::getId, inPackage).eq(SysMenu::getStatus, 0))
                .stream()
                .filter(m -> m.getPermission() == null || m.getPermission().isBlank() || own.contains(m.getPermission()))
                .sorted(Comparator.comparing(SysMenu::getSort, Comparator.nullsFirst(Comparator.naturalOrder()))
                        .thenComparing(SysMenu::getId))
                .map(convert::toNode)
                .toList();
    }

    // ------------------------------------------------------------------ 新增 / 修改 / 删除

    @Transactional
    public RoleResp create(RoleCreateReq req) {
        SysRole role = new SysRole();
        role.setCode(req.code());
        role.setName(req.name().trim());
        role.setType(SysRole.TYPE_CUSTOM);
        role.setDataScope(DataScopeGrant.SELF_ONLY);   // 最小权限:默认仅本人,需要更宽的范围再显式设置
        role.setSort(req.sort() == null ? 0 : req.sort());
        role.setStatus(0);
        role.setRemark(req.remark());
        roleMapper.insert(role);
        AuditContext.bizId(role.getId());
        AuditContext.changes(AuditDiff.of(null, role));
        return convert.toResp(role);
    }

    @Transactional
    public RoleResp update(Long id, RoleUpdateReq req) {
        SysRole role = require(id);
        guard.requireRoleWithinOperator(role);
        boolean statusChanged = req.status() != null && !req.status().equals(role.getStatus());
        if (statusChanged && isBuiltin(role)) {
            throw new ShiException(CommonErrorCode.FORBIDDEN, "内置角色不能停用");
        }

        patch(role, change -> {
            if (req.name() != null) {
                change.setName(req.name().trim());
            }
            if (req.sort() != null) {
                change.setSort(req.sort());
            }
            if (req.status() != null) {
                change.setStatus(req.status());
            }
            if (req.remark() != null) {
                change.setRemark(req.remark());
            }
        });
        if (statusChanged) {
            versions.bumpTenant(role.getTenantId());
        }
        SysRole after = require(id);
        AuditContext.changes(AuditDiff.of(role, after));
        return convert.toResp(after);
    }

    @Transactional
    public void delete(Long id) {
        SysRole role = require(id);
        if (isBuiltin(role)) {
            throw new ShiException(CommonErrorCode.FORBIDDEN, "内置角色不能删除");
        }
        guard.requireRoleWithinOperator(role);
        if (userRoleMapper.countByRoleId(id) > 0) {
            throw new ShiException(CommonErrorCode.CONFLICT, "角色已分配给用户,请先取消分配");
        }
        roleMapper.deleteById(id);
        roleMenuMapper.deleteByRoleId(id);
        roleDeptMapper.deleteByRoleId(id);
        AuditContext.changes(AuditDiff.of(role, null));
    }

    // ------------------------------------------------------------------ 授权

    @Transactional
    public RoleDetailResp assignMenus(Long id, Collection<Long> requested) {
        SysRole role = require(id);
        requireMutableGrant(role);
        guard.requireRoleWithinOperator(role);          // 不能修改权限高于自己的角色

        Set<Long> menuIds = new LinkedHashSet<>(requested);
        List<SysMenu> menus = menuIds.isEmpty() ? List.of()
                : menuMapper.selectList(new LambdaQueryWrapper<SysMenu>().in(SysMenu::getId, menuIds));
        if (menus.size() != menuIds.size() || menus.stream().anyMatch(m -> !Integer.valueOf(0).equals(m.getStatus()))) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "包含不存在或已停用的菜单");
        }
        // 1) 套餐是上限:套餐之外的菜单直接拒绝;2) 不能授予自己没有的权限
        guard.requireWithinPackage(menuIds, packageMenuMapper.selectMenuIds(guard.currentPackageId()));
        guard.requirePermissionsCovered(menus.stream().map(SysMenu::getPermission)
                .filter(p -> p != null && !p.isBlank()).toList(), "所选菜单");

        List<Long> beforeMenus = roleMenuMapper.selectMenuIds(id);
        roleMenuMapper.deleteByRoleId(id);
        if (!menuIds.isEmpty()) {
            roleMenuMapper.insertBatch(role.getTenantId(), id, menuIds);
        }
        versions.bumpTenant(role.getTenantId());
        AuditContext.changes(AuditDiff.collection("menuIds", "菜单权限", beforeMenus, menuIds));
        return get(id);
    }

    @Transactional
    public RoleDetailResp assignDataScope(Long id, RoleDataScopeReq req) {
        SysRole role = require(id);
        requireMutableGrant(role);
        guard.requireRoleWithinOperator(role);

        boolean custom = req.dataScope() == DataScopeGrant.CUSTOM;
        Set<Long> deptIds = custom && req.deptIds() != null ? new LinkedHashSet<>(req.deptIds()) : Set.of();
        if (custom && deptIds.isEmpty()) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "自定义数据范围必须指定部门");
        }
        if (custom && deptIds.stream().anyMatch(Objects::isNull)) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "部门不能为空");
        }
        if (!deptIds.isEmpty()
                && deptMapper.selectCount(new LambdaQueryWrapper<SysDept>().in(SysDept::getId, deptIds)) != deptIds.size()) {
            // 部门查询受租户隔离:其他租户的部门 ID 同样表现为"不存在"
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "包含不存在的部门");
        }
        // 不能设置比自己更宽的范围;自定义部门必须都是自己可见的部门
        guard.requireScopeCovered(List.of(req.dataScope()), deptIds, "该角色");

        List<Long> beforeDepts = roleDeptMapper.selectDeptIds(id);
        patch(role, change -> change.setDataScope(req.dataScope()));
        roleDeptMapper.deleteByRoleId(id);
        if (!deptIds.isEmpty()) {
            roleDeptMapper.insertBatch(role.getTenantId(), id, deptIds);
        }
        versions.bumpTenant(role.getTenantId());
        AuditContext.changes(AuditDiff.of(role, require(id)));
        AuditContext.changes(AuditDiff.collection("deptIds", "自定义数据范围部门", beforeDepts, deptIds));
        return get(id);
    }

    // ------------------------------------------------------------------ 内部

    private SysRole require(Long id) {
        SysRole role = roleMapper.selectById(id);
        if (role == null) {
            throw new ShiException(CommonErrorCode.NOT_FOUND);
        }
        return role;
    }

    private static boolean isBuiltin(SysRole role) {
        return Integer.valueOf(SysRole.TYPE_BUILTIN).equals(role.getType());
    }

    /** 内置角色的授权由平台维护(套餐变化时同步),租户管理员不能改。 */
    private static void requireMutableGrant(SysRole role) {
        if (isBuiltin(role)) {
            throw new ShiException(CommonErrorCode.FORBIDDEN, "内置角色的授权不能修改");
        }
    }

    private void patch(SysRole current, java.util.function.Consumer<SysRole> change) {
        SysRole patch = new SysRole();
        patch.setId(current.getId());
        patch.setVersion(current.getVersion());
        change.accept(patch);
        if (roleMapper.updateById(patch) == 0) {
            throw new ShiException(CommonErrorCode.CONFLICT);
        }
    }
}
