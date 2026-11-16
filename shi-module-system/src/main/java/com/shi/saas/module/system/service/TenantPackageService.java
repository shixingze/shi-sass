package com.shi.saas.module.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.PageResult;
import com.shi.saas.common.api.ShiException;
import com.shi.saas.common.util.Like;
import com.shi.saas.framework.audit.AuditContext;
import com.shi.saas.framework.audit.AuditDiff;
import com.shi.saas.module.system.convert.MenuConvert;
import com.shi.saas.module.system.convert.PackageConvert;
import com.shi.saas.module.system.dto.menu.MenuNodeResp;
import com.shi.saas.module.system.dto.tenant.PackageBrief;
import com.shi.saas.module.system.dto.tenant.PackageCreateReq;
import com.shi.saas.module.system.dto.tenant.PackageDetailResp;
import com.shi.saas.module.system.dto.tenant.PackageQuery;
import com.shi.saas.module.system.dto.tenant.PackageResp;
import com.shi.saas.module.system.dto.tenant.PackageUpdateReq;
import com.shi.saas.module.system.entity.SysMenu;
import com.shi.saas.module.system.entity.SysTenantPackage;
import com.shi.saas.module.system.mapper.PackageMenuMapper;
import com.shi.saas.module.system.mapper.SysMenuMapper;
import com.shi.saas.module.system.mapper.SysTenantMapper;
import com.shi.saas.module.system.mapper.SysTenantPackageMapper;
import com.shi.saas.module.system.policy.PlatformGuard;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * 租户套餐:租户所能获得权限的上限(只有平台租户能管理)。
 * <ul>
 *   <li>套餐只能包含启用的菜单,且不能包含平台专属功能(菜单、租户、套餐、安全体检管理):
 *       否则普通租户的管理员就能看到甚至操作全局数据;</li>
 *   <li>平台内置套餐(ID=1)等于全部菜单,随菜单增删自动维护,只能改名称和备注,不能停用、删除;</li>
 *   <li>修改套餐菜单后,立即把所有使用它的租户同步:内置租户管理员角色等于套餐全部菜单,
 *       其他角色超出套餐的菜单被收回,并推进各租户的权限版本({@link TenantAuthorizationSync});</li>
 *   <li>正在被租户使用的套餐不能删除;停用只影响"之后不能再分配给租户",已使用它的租户不受影响。</li>
 * </ul>
 */
@Service
public class TenantPackageService {

    private static final String PLATFORM_ONLY = "租户套餐只对平台管理员开放";

    private final SysTenantPackageMapper packageMapper;
    private final PackageMenuMapper packageMenuMapper;
    private final SysMenuMapper menuMapper;
    private final SysTenantMapper tenantMapper;
    private final TenantAuthorizationSync sync;
    private final PackageConvert convert;
    private final MenuConvert menuConvert;

    public TenantPackageService(SysTenantPackageMapper packageMapper, PackageMenuMapper packageMenuMapper,
                                SysMenuMapper menuMapper, SysTenantMapper tenantMapper, TenantAuthorizationSync sync,
                                PackageConvert convert, MenuConvert menuConvert) {
        this.packageMapper = packageMapper;
        this.packageMenuMapper = packageMenuMapper;
        this.menuMapper = menuMapper;
        this.tenantMapper = tenantMapper;
        this.sync = sync;
        this.convert = convert;
        this.menuConvert = menuConvert;
    }

    // ------------------------------------------------------------------ 查询

    public PageResult<PackageResp> page(PackageQuery query) {
        PlatformGuard.requirePlatformTenant(PLATFORM_ONLY);
        String keyword = Like.escape(query.keyword());
        Page<SysTenantPackage> page = packageMapper.selectPage(Page.of(query.page(), query.size()),
                new LambdaQueryWrapper<SysTenantPackage>()
                        .like(keyword != null, SysTenantPackage::getName, keyword)
                        .eq(query.status() != null, SysTenantPackage::getStatus, query.status())
                        .orderByAsc(SysTenantPackage::getId));
        Map<Long, Long> usage = usage(page.getRecords().stream().map(SysTenantPackage::getId).toList());
        List<PackageResp> records = page.getRecords().stream()
                .map(p -> convert.toResp(p, usage.getOrDefault(p.getId(), 0L))).toList();
        return new PageResult<>(records, page.getTotal(), page.getCurrent(), page.getSize());
    }

    /** 启用的套餐,用于租户表单的下拉框。内置套餐只属于平台租户,不出现在选项里。 */
    public List<PackageBrief> options() {
        PlatformGuard.requirePlatformTenant(PLATFORM_ONLY);
        return packageMapper.selectList(new LambdaQueryWrapper<SysTenantPackage>()
                        .eq(SysTenantPackage::getStatus, 0)
                        .ne(SysTenantPackage::getId, PlatformGuard.PLATFORM_PACKAGE_ID)
                        .orderByAsc(SysTenantPackage::getId))
                .stream().map(convert::toBrief).toList();
    }

    public PackageDetailResp get(Long id) {
        PlatformGuard.requirePlatformTenant(PLATFORM_ONLY);
        SysTenantPackage pkg = require(id);
        return new PackageDetailResp(view(pkg), packageMenuMapper.selectMenuIds(id));
    }

    /** 套餐可以选择的菜单:启用且不属于平台专属功能。 */
    public List<MenuNodeResp> menuOptions() {
        PlatformGuard.requirePlatformTenant(PLATFORM_ONLY);
        return menuMapper.selectList(new LambdaQueryWrapper<SysMenu>().eq(SysMenu::getStatus, 0)).stream()
                .filter(m -> !PlatformGuard.isPlatformOnly(m.getPermission()))
                .sorted(MenuService.displayOrder())
                .map(menuConvert::toNode)
                .toList();
    }

    // ------------------------------------------------------------------ 新增 / 修改 / 删除

    @Transactional
    public PackageDetailResp create(PackageCreateReq req) {
        PlatformGuard.requirePlatformTenant(PLATFORM_ONLY);
        String name = req.name().trim();
        requireNameFree(name, null);
        Set<Long> menuIds = requireAssignableMenus(req.menuIds());

        SysTenantPackage pkg = new SysTenantPackage();
        pkg.setName(name);
        pkg.setStatus(0);
        pkg.setRemark(req.remark());
        try {
            packageMapper.insert(pkg);
        } catch (DuplicateKeyException e) {
            throw new ShiException(CommonErrorCode.CONFLICT, "套餐名称已存在");
        }
        if (!menuIds.isEmpty()) {
            packageMenuMapper.insertBatch(pkg.getId(), menuIds);
        }
        AuditContext.bizId(pkg.getId());
        AuditContext.changes(AuditDiff.of(null, pkg));
        AuditContext.changes(AuditDiff.collection("menuIds", "套餐菜单", List.of(), menuIds));
        return new PackageDetailResp(view(pkg), List.copyOf(menuIds));
    }

    @Transactional
    public PackageDetailResp update(Long id, PackageUpdateReq req) {
        PlatformGuard.requirePlatformTenant(PLATFORM_ONLY);
        SysTenantPackage current = require(id);
        boolean builtin = id == PlatformGuard.PLATFORM_PACKAGE_ID;
        if (builtin && req.menuIds() != null) {
            throw new ShiException(CommonErrorCode.FORBIDDEN, "平台内置套餐包含全部菜单,随菜单自动维护,不能修改菜单");
        }
        if (builtin && req.status() != null && req.status() != 0) {
            throw new ShiException(CommonErrorCode.FORBIDDEN, "平台内置套餐不能停用");
        }
        String name = req.name() == null ? null : req.name().trim();
        if (name != null && !name.equals(current.getName())) {
            requireNameFree(name, id);
        }
        Set<Long> wanted = req.menuIds() == null ? null : requireAssignableMenus(req.menuIds());

        patch(current, change -> {
            change.setName(name);
            change.setStatus(req.status());
            change.setRemark(req.remark());
        });
        SysTenantPackage after = require(id);
        AuditContext.changes(AuditDiff.of(current, after));

        if (wanted != null) {
            List<Long> before = packageMenuMapper.selectMenuIds(id);
            if (!new LinkedHashSet<>(before).equals(wanted)) {
                packageMenuMapper.deleteByPackageId(id);
                if (!wanted.isEmpty()) {
                    packageMenuMapper.insertBatch(id, wanted);
                }
                // 套餐是租户权限的上限:同步内置管理员角色、收回超出套餐的授权,并让这些租户的在线用户即时重载
                sync.syncPackage(id);
                AuditContext.changes(AuditDiff.collection("menuIds", "套餐菜单", before, wanted));
            }
        }
        return new PackageDetailResp(view(after), packageMenuMapper.selectMenuIds(id));
    }

    @Transactional
    public void delete(Long id) {
        PlatformGuard.requirePlatformTenant(PLATFORM_ONLY);
        SysTenantPackage pkg = require(id);
        if (id == PlatformGuard.PLATFORM_PACKAGE_ID) {
            throw new ShiException(CommonErrorCode.FORBIDDEN, "平台内置套餐不能删除");
        }
        long inUse = usage(List.of(id)).getOrDefault(id, 0L);
        if (inUse > 0) {
            throw new ShiException(CommonErrorCode.CONFLICT, "套餐正在被 " + inUse + " 个租户使用,请先为这些租户更换套餐");
        }
        packageMapper.deleteById(id);
        packageMenuMapper.deleteByPackageId(id);
        AuditContext.changes(AuditDiff.of(pkg, null));
    }

    // ------------------------------------------------------------------ 内部

    /** 菜单必须都存在、启用,且不属于平台专属功能。 */
    private Set<Long> requireAssignableMenus(Collection<Long> requested) {
        Set<Long> menuIds = new LinkedHashSet<>(requested);
        if (menuIds.stream().anyMatch(java.util.Objects::isNull)) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "菜单不能为空");
        }
        if (menuIds.isEmpty()) {
            return menuIds;
        }
        List<SysMenu> menus = menuMapper.selectList(new LambdaQueryWrapper<SysMenu>().in(SysMenu::getId, menuIds));
        if (menus.size() != menuIds.size() || menus.stream().anyMatch(m -> !Integer.valueOf(0).equals(m.getStatus()))) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "包含不存在或已停用的菜单");
        }
        Set<String> platformOnly = menus.stream().map(SysMenu::getPermission)
                .filter(PlatformGuard::isPlatformOnly).collect(Collectors.toCollection(TreeSet::new));
        if (!platformOnly.isEmpty()) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "套餐不能包含平台专属功能:" + String.join("、", platformOnly));
        }
        return menuIds;
    }

    private void requireNameFree(String name, Long exceptId) {
        boolean taken = packageMapper.exists(new LambdaQueryWrapper<SysTenantPackage>()
                .eq(SysTenantPackage::getName, name).ne(exceptId != null, SysTenantPackage::getId, exceptId));
        if (taken) {
            throw new ShiException(CommonErrorCode.CONFLICT, "套餐名称已存在");
        }
    }

    private SysTenantPackage require(Long id) {
        SysTenantPackage pkg = packageMapper.selectById(id);
        if (pkg == null) {
            throw new ShiException(CommonErrorCode.NOT_FOUND);
        }
        return pkg;
    }

    private PackageResp view(SysTenantPackage pkg) {
        return convert.toResp(pkg, usage(List.of(pkg.getId())).getOrDefault(pkg.getId(), 0L));
    }

    private Map<Long, Long> usage(Collection<Long> packageIds) {
        if (packageIds.isEmpty()) {
            return Map.of();
        }
        return tenantMapper.countByPackages(packageIds).stream()
                .collect(Collectors.toMap(SysTenantMapper.PackageUsage::getPackageId, SysTenantMapper.PackageUsage::getTotal));
    }

    /** 只更新指定字段(null 的字段保持不变),并带上乐观锁版本。 */
    private void patch(SysTenantPackage current, Consumer<SysTenantPackage> change) {
        SysTenantPackage patch = new SysTenantPackage();
        patch.setId(current.getId());
        patch.setVersion(current.getVersion());
        change.accept(patch);
        try {
            if (packageMapper.updateById(patch) == 0) {
                throw new ShiException(CommonErrorCode.CONFLICT);
            }
        } catch (DuplicateKeyException e) {
            throw new ShiException(CommonErrorCode.CONFLICT, "套餐名称已存在");
        }
    }
}
