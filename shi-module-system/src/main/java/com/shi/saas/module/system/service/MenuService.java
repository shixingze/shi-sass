package com.shi.saas.module.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.ShiException;
import com.shi.saas.framework.audit.AuditContext;
import com.shi.saas.framework.audit.AuditDiff;
import com.shi.saas.framework.security.PermissionVersionService;
import com.shi.saas.framework.tenant.TenantContext;
import com.shi.saas.module.system.convert.MenuConvert;
import com.shi.saas.module.system.dto.menu.MenuCreateReq;
import com.shi.saas.module.system.dto.menu.MenuResp;
import com.shi.saas.module.system.dto.menu.MenuUpdateReq;
import com.shi.saas.module.system.entity.SysMenu;
import com.shi.saas.module.system.entity.SysTenant;
import com.shi.saas.module.system.mapper.PackageMenuMapper;
import com.shi.saas.module.system.mapper.RoleMenuMapper;
import com.shi.saas.module.system.mapper.SysMenuMapper;
import com.shi.saas.module.system.mapper.SysTenantMapper;
import com.shi.saas.module.system.policy.PlatformGuard;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;

/**
 * 菜单与权限点目录(全局数据,只有平台租户能管理)。
 * <ul>
 *   <li>新菜单只进入平台内置套餐(它始终等于全部菜单),普通租户要用得到,需要平台管理员把它加进套餐;</li>
 *   <li>权限标识、类型、上级创建后不可改:权限标识被代码里的 {@code @PreAuthorize} 和已有授权引用,改了等于改变授权含义;</li>
 *   <li>迁移脚本里的内置菜单(ID &lt; 10000)不能删除,管理菜单自身的权限点不能停用,避免把平台管理员锁在门外;</li>
 *   <li>菜单被停用或删除后,所有在线用户立即失去对应权限({@code bumpGlobal})。</li>
 * </ul>
 */
@Service
public class MenuService {

    private static final String PLATFORM_ONLY = "菜单管理只对平台管理员开放";
    private static final int DIRECTORY = 1;
    private static final int MENU = 2;
    private static final int BUTTON = 3;
    /** 前端自带页面的路径(登录、改密、概览、无权限、根),菜单不能占用。 */
    private static final java.util.Set<String> RESERVED_PATHS =
            java.util.Set.of("/", "/login", "/change-password", "/dashboard", "/403");

    private final SysMenuMapper menuMapper;
    private final PackageMenuMapper packageMenuMapper;
    private final RoleMenuMapper roleMenuMapper;
    private final SysTenantMapper tenantMapper;
    private final TenantAuthorizationSync sync;
    private final PermissionVersionService versions;
    private final MenuConvert convert;

    public MenuService(SysMenuMapper menuMapper, PackageMenuMapper packageMenuMapper, RoleMenuMapper roleMenuMapper,
                       SysTenantMapper tenantMapper, TenantAuthorizationSync sync, PermissionVersionService versions,
                       MenuConvert convert) {
        this.menuMapper = menuMapper;
        this.packageMenuMapper = packageMenuMapper;
        this.roleMenuMapper = roleMenuMapper;
        this.tenantMapper = tenantMapper;
        this.sync = sync;
        this.versions = versions;
        this.convert = convert;
    }

    /** 全部菜单(含停用),平铺,前端按 parentId 组树。 */
    public List<MenuResp> list() {
        PlatformGuard.requirePlatformTenant(PLATFORM_ONLY);
        return convert.toRespList(menuMapper.selectList(new LambdaQueryWrapper<SysMenu>()
                .orderByAsc(SysMenu::getSort).orderByAsc(SysMenu::getId)));
    }

    public MenuResp get(Long id) {
        PlatformGuard.requirePlatformTenant(PLATFORM_ONLY);
        return convert.toResp(require(id));
    }

    @Transactional
    public MenuResp create(MenuCreateReq req) {
        PlatformGuard.requirePlatformTenant(PLATFORM_ONLY);
        int type = req.type();
        String permission = req.permission() == null || req.permission().isBlank() ? null : req.permission().trim();
        validateShape(type, permission, req);
        validateParent(req.parentId(), type);
        if (permission != null && menuMapper.exists(new LambdaQueryWrapper<SysMenu>().eq(SysMenu::getPermission, permission))) {
            throw new ShiException(CommonErrorCode.CONFLICT, "权限标识已存在:" + permission);
        }
        if (type == MENU) {
            requireRoutableAndFree(blankToNull(req.path()), null);
        }

        SysMenu menu = new SysMenu();
        menu.setParentId(req.parentId());
        menu.setName(req.name().trim());
        menu.setType(type);
        menu.setPermission(permission);
        menu.setPath(blankToNull(req.path()));
        menu.setComponent(blankToNull(req.component()));
        menu.setIcon(blankToNull(req.icon()));
        menu.setSort(req.sort() == null ? 0 : req.sort());
        menu.setVisible(req.visible() == null ? 1 : req.visible());
        menu.setKeepAlive(req.keepAlive() == null ? 1 : req.keepAlive());
        menu.setStatus(0);
        try {
            menuMapper.insert(menu);
        } catch (DuplicateKeyException e) {
            throw new ShiException(CommonErrorCode.CONFLICT, "权限标识已存在:" + permission);
        }

        // 平台内置套餐始终等于全部菜单:新菜单加入套餐,并同步平台租户的内置管理员角色(同时推进平台租户的权限版本)
        packageMenuMapper.insertBatch(PlatformGuard.PLATFORM_PACKAGE_ID, List.of(menu.getId()));
        sync.syncTenant(PlatformGuard.PLATFORM_TENANT_ID, PlatformGuard.PLATFORM_PACKAGE_ID);

        AuditContext.bizId(menu.getId());
        AuditContext.changes(AuditDiff.of(null, menu));
        return convert.toResp(menu);
    }

    @Transactional
    public MenuResp update(Long id, MenuUpdateReq req) {
        PlatformGuard.requirePlatformTenant(PLATFORM_ONLY);
        SysMenu current = require(id);
        boolean statusChanged = req.status() != null && !req.status().equals(current.getStatus());
        if (statusChanged && req.status() == 1 && isMenuAdministration(current)) {
            throw new ShiException(CommonErrorCode.FORBIDDEN, "管理菜单自身的权限点不能停用");
        }
        requireShape(current, req);
        if (current.getType() == MENU && req.path() != null && !req.path().equals(current.getPath())) {
            requireRoutableAndFree(req.path(), id);
        }

        SysMenu patch = new SysMenu();
        patch.setId(id);
        patch.setVersion(current.getVersion());
        patch.setName(req.name() == null ? null : req.name().trim());
        patch.setPath(req.path());
        patch.setComponent(req.component());
        patch.setIcon(req.icon());
        patch.setSort(req.sort());
        patch.setVisible(req.visible());
        patch.setKeepAlive(req.keepAlive());
        patch.setStatus(req.status());
        if (menuMapper.updateById(patch) == 0) {
            throw new ShiException(CommonErrorCode.CONFLICT);
        }
        if (statusChanged || navigationChanged(current, req)) {
            // 停用/启用会改变所有拥有该菜单的租户的有效权限;名称、路径、排序、显隐等会改变导航树,
            // 同样让在线用户重载(前端随之重新拉取 /auth/me,侧栏与路由无需重新登录就能更新)
            versions.bumpGlobal();
        }
        SysMenu after = require(id);
        AuditContext.changes(AuditDiff.of(current, after));
        return convert.toResp(after);
    }

    @Transactional
    public void delete(Long id) {
        PlatformGuard.requirePlatformTenant(PLATFORM_ONLY);
        SysMenu menu = require(id);
        if (id < MenuConvert.SEED_ID_LIMIT) {
            throw new ShiException(CommonErrorCode.FORBIDDEN, "内置菜单不能删除,可以停用");
        }
        if (menuMapper.exists(new LambdaQueryWrapper<SysMenu>().eq(SysMenu::getParentId, id))) {
            throw new ShiException(CommonErrorCode.CONFLICT, "存在子菜单,请先删除子菜单");
        }

        menuMapper.deleteById(id);
        packageMenuMapper.deleteByMenuId(id);
        // 角色-菜单是租户表:逐个租户清理(拦截器要求显式的租户上下文)。不依赖"只有用到该菜单所在套餐的租户才有残留"的假设
        for (SysTenant tenant : tenantMapper.selectList(null)) {
            TenantContext.runAs(tenant.getId(), () -> roleMenuMapper.deleteByMenuId(id));
        }
        versions.bumpGlobal();
        AuditContext.changes(AuditDiff.of(menu, null));
    }

    // ------------------------------------------------------------------ 校验

    /** 本次修改是否改变了导航树里可见的内容(null 表示不修改)。 */
    private static boolean navigationChanged(SysMenu current, MenuUpdateReq req) {
        return differs(req.name() == null ? null : req.name().trim(), current.getName())
                || differs(req.path(), current.getPath())
                || differs(req.component(), current.getComponent())
                || differs(req.icon(), current.getIcon())
                || differs(req.sort(), current.getSort())
                || differs(req.visible(), current.getVisible())
                || differs(req.keepAlive(), current.getKeepAlive());
    }

    private static boolean differs(Object requested, Object current) {
        return requested != null && !requested.equals(current);
    }

    /** 目录没有权限标识;菜单、按钮必须有;菜单必须有路由。 */
    private static void validateShape(int type, String permission, MenuCreateReq req) {
        if (type == DIRECTORY && permission != null) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "目录不能设置权限标识");
        }
        if (type != DIRECTORY && permission == null) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "菜单和按钮必须设置权限标识");
        }
        if (type != BUTTON && (req.path() == null || req.path().isBlank())) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "目录和菜单必须设置路由路径");
        }
        if (type == BUTTON && (req.path() != null || req.component() != null)) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "按钮不能设置路由路径和组件");
        }
    }

    /** 修改时同样不允许把按钮改出路由、把目录改出组件之类的无意义组合。 */
    private static void requireShape(SysMenu current, MenuUpdateReq req) {
        if (current.getType() == BUTTON && (req.path() != null || req.component() != null)) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "按钮不能设置路由路径和组件");
        }
    }

    /**
     * 菜单的路由路径会成为前端路由:不能与应用自带页面重名,也不能被两个菜单同时使用(后者会让其中一个永远打不开)。
     * 目录的路径只是分组前缀,不参与路由,不受此限。
     */
    private void requireRoutableAndFree(String path, Long exceptId) {
        if (RESERVED_PATHS.contains(path)) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "路由路径 " + path + " 是应用自带页面,不能用于菜单");
        }
        if (menuMapper.exists(new LambdaQueryWrapper<SysMenu>().eq(SysMenu::getType, MENU).eq(SysMenu::getPath, path)
                .ne(exceptId != null, SysMenu::getId, exceptId))) {
            throw new ShiException(CommonErrorCode.CONFLICT, "路由路径已被其他菜单使用:" + path);
        }
    }

    private void validateParent(Long parentId, int type) {
        if (parentId == 0L) {
            if (type == BUTTON) {
                throw new ShiException(CommonErrorCode.BAD_REQUEST, "按钮必须挂在菜单下");
            }
            return;
        }
        SysMenu parent = menuMapper.selectById(parentId);
        if (parent == null) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "上级菜单不存在");
        }
        boolean allowed = switch (type) {
            case DIRECTORY, MENU -> parent.getType() == DIRECTORY;
            default -> parent.getType() == MENU;
        };
        if (!allowed) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, type == BUTTON ? "按钮必须挂在菜单下" : "目录和菜单只能挂在目录下或根下");
        }
    }

    private SysMenu require(Long id) {
        SysMenu menu = menuMapper.selectById(id);
        if (menu == null) {
            throw new ShiException(CommonErrorCode.NOT_FOUND);
        }
        return menu;
    }

    /** 管理菜单本身的权限点(system:menu:*)被停用后,平台管理员就无法再启用回来。 */
    private static boolean isMenuAdministration(SysMenu menu) {
        return menu.getPermission() != null && menu.getPermission().startsWith("system:menu:");
    }

    static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /** 排序规则:先按 sort,再按 id,保证同级菜单的展示顺序稳定。 */
    static Comparator<SysMenu> displayOrder() {
        return Comparator.comparing(SysMenu::getSort, Comparator.nullsFirst(Comparator.naturalOrder()))
                .thenComparing(SysMenu::getId);
    }
}
