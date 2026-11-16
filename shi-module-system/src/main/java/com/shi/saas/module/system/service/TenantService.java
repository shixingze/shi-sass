package com.shi.saas.module.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.PageResult;
import com.shi.saas.common.api.ShiException;
import com.shi.saas.common.util.Like;
import com.shi.saas.framework.audit.AuditContext;
import com.shi.saas.framework.audit.AuditDiff;
import com.shi.saas.framework.audit.FieldChange;
import com.shi.saas.framework.dataclass.Level;
import com.shi.saas.framework.dataclass.MaskType;
import com.shi.saas.framework.dataclass.SensitiveDataMasker;
import com.shi.saas.framework.security.DataScopeGrant;
import com.shi.saas.framework.security.PermissionVersionService;
import com.shi.saas.framework.security.SessionLoginSupport;
import com.shi.saas.framework.tenant.TenantContext;
import com.shi.saas.framework.tx.AfterCommit;
import com.shi.saas.module.system.convert.TenantConvert;
import com.shi.saas.module.system.dto.user.ResetPasswordResp;
import com.shi.saas.module.system.dto.common.StatusReq;
import com.shi.saas.module.system.dto.tenant.TenantAdminResetReq;
import com.shi.saas.module.system.dto.tenant.TenantAdminResp;
import com.shi.saas.module.system.dto.tenant.TenantCreateReq;
import com.shi.saas.module.system.dto.tenant.TenantCreateResp;
import com.shi.saas.module.system.dto.tenant.TenantOptionResp;
import com.shi.saas.module.system.dto.tenant.TenantQuery;
import com.shi.saas.module.system.dto.tenant.TenantResp;
import com.shi.saas.module.system.dto.tenant.TenantUpdateReq;
import com.shi.saas.module.system.entity.SysDept;
import com.shi.saas.module.system.entity.SysRole;
import com.shi.saas.module.system.entity.SysTenant;
import com.shi.saas.module.system.entity.SysTenantPackage;
import com.shi.saas.module.system.entity.SysUser;
import com.shi.saas.module.system.mapper.PackageMenuMapper;
import com.shi.saas.module.system.mapper.SysDeptMapper;
import com.shi.saas.module.system.mapper.SysRoleMapper;
import com.shi.saas.module.system.mapper.SysTenantMapper;
import com.shi.saas.module.system.mapper.SysTenantPackageMapper;
import com.shi.saas.module.system.mapper.SysUserMapper;
import com.shi.saas.module.system.mapper.UserRoleMapper;
import com.shi.saas.module.system.policy.PasswordPolicy;
import com.shi.saas.module.system.policy.PlatformGuard;
import com.shi.saas.module.system.api.event.TenantCreatedEvent;
import com.shi.saas.module.system.spi.TenantInitializer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 租户管理(只有平台租户能操作)。
 * <ul>
 *   <li>新增租户时在新租户的上下文里一次性建好:根部门、内置租户管理员角色(菜单 = 套餐全部菜单)、初始管理员账号(首次登录必须改密码);</li>
 *   <li>换套餐立即同步该租户的授权({@link TenantAuthorizationSync});停用、过期、删除、换套餐都会推进租户权限版本,
 *       在线用户下次请求即被重载:租户不可用时会话直接结束;</li>
 *   <li>平台租户本身不能停用、过期、删除、换套餐;平台内置套餐只能给平台租户;</li>
 *   <li>删除是逻辑删除:租户的业务数据保留,编码和域名可被新租户复用(新租户有新的 ID,不会继承旧数据)。</li>
 * </ul>
 */
@Service
public class TenantService {

    private static final String PLATFORM_ONLY = "租户管理只对平台管理员开放";

    private final SysTenantMapper tenantMapper;
    private final SysTenantPackageMapper packageMapper;
    private final PackageMenuMapper packageMenuMapper;
    private final SysDeptMapper deptMapper;
    private final SysRoleMapper roleMapper;
    private final SysUserMapper userMapper;
    private final UserRoleMapper userRoleMapper;
    private final PasswordEncoder encoder;
    private final PasswordPolicy policy;
    private final TenantAuthorizationSync sync;
    private final PermissionVersionService versions;
    private final SessionLoginSupport sessions;
    private final TenantConvert convert;
    private final ObjectProvider<TenantInitializer> initializers;
    private final ApplicationEventPublisher events;

    public TenantService(SysTenantMapper tenantMapper, SysTenantPackageMapper packageMapper,
                         PackageMenuMapper packageMenuMapper, SysDeptMapper deptMapper, SysRoleMapper roleMapper,
                         SysUserMapper userMapper, UserRoleMapper userRoleMapper, PasswordEncoder encoder,
                         PasswordPolicy policy, TenantAuthorizationSync sync, PermissionVersionService versions,
                         SessionLoginSupport sessions, TenantConvert convert,
                         ObjectProvider<TenantInitializer> initializers, ApplicationEventPublisher events) {
        this.tenantMapper = tenantMapper;
        this.packageMapper = packageMapper;
        this.packageMenuMapper = packageMenuMapper;
        this.deptMapper = deptMapper;
        this.roleMapper = roleMapper;
        this.userMapper = userMapper;
        this.userRoleMapper = userRoleMapper;
        this.encoder = encoder;
        this.policy = policy;
        this.sync = sync;
        this.versions = versions;
        this.sessions = sessions;
        this.convert = convert;
        this.initializers = initializers;
        this.events = events;
    }

    // ------------------------------------------------------------------ 查询

    public PageResult<TenantResp> page(TenantQuery query) {
        PlatformGuard.requirePlatformTenant(PLATFORM_ONLY);
        String keyword = Like.escape(query.keyword());
        Page<SysTenant> page = tenantMapper.selectPage(Page.of(query.page(), query.size()),
                new LambdaQueryWrapper<SysTenant>()
                        .and(keyword != null, w -> w.like(SysTenant::getCode, keyword).or().like(SysTenant::getName, keyword))
                        .eq(query.status() != null, SysTenant::getStatus, query.status())
                        .eq(query.packageId() != null, SysTenant::getPackageId, query.packageId())
                        .orderByAsc(SysTenant::getId));
        Map<Long, String> names = packageNames(page.getRecords().stream().map(SysTenant::getPackageId).toList());
        List<TenantResp> records = page.getRecords().stream()
                .map(t -> convert.toResp(t, names.get(t.getPackageId()))).toList();
        return new PageResult<>(records, page.getTotal(), page.getCurrent(), page.getSize());
    }

    public TenantResp get(Long id) {
        PlatformGuard.requirePlatformTenant(PLATFORM_ONLY);
        return view(require(id));
    }

    /**
     * 登录页的租户下拉:未登录即可访问,因此只返回「编码 + 名称」,且只列启用中的租户。
     * 不做平台校验(登录时还不知道是哪个租户);过期租户允许出现在列表里,登录时由 LoginService 给出明确提示。
     */
    public List<TenantOptionResp> loginOptions() {
        return tenantMapper.selectList(new LambdaQueryWrapper<SysTenant>()
                        .select(SysTenant::getCode, SysTenant::getName)
                        .eq(SysTenant::getStatus, 0)
                        .orderByAsc(SysTenant::getCode))
                .stream()
                .map(t -> new TenantOptionResp(t.getCode(), t.getName()))
                .toList();
    }

    // ------------------------------------------------------------------ 新增

    @Transactional
    public TenantCreateResp create(TenantCreateReq req) {
        PlatformGuard.requirePlatformTenant(PLATFORM_ONLY);
        SysTenantPackage pkg = requireAssignablePackage(req.packageId());
        int maxUsers = req.maxUsers() == null ? -1 : req.maxUsers();
        requireValidMaxUsers(maxUsers);
        if (req.expireAt() != null && !req.expireAt().isAfter(LocalDateTime.now(ZoneOffset.UTC))) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "到期时间必须晚于当前时间");
        }
        String code = req.code().trim();
        String domain = blankToNull(req.domain());
        requireCodeFree(code);
        requireDomainFree(domain, null);

        String username = req.adminUsername().trim();
        boolean generated = req.adminPassword() == null || req.adminPassword().isBlank();
        String password = generated ? policy.generate(username) : req.adminPassword();
        policy.validate(password, username);

        SysTenant tenant = new SysTenant();
        tenant.setCode(code);
        tenant.setName(req.name().trim());
        tenant.setPackageId(pkg.getId());
        tenant.setContactName(blankToNull(req.contactName()));
        tenant.setContactPhone(blankToNull(req.contactPhone()));
        tenant.setDomain(domain);
        tenant.setMaxUsers(maxUsers);
        tenant.setExpireAt(req.expireAt());
        tenant.setStatus(0);
        tenant.setRemark(blankToNull(req.remark()));
        try {
            tenantMapper.insert(tenant);
        } catch (DuplicateKeyException e) {
            throw new ShiException(CommonErrorCode.CONFLICT, "租户编码或域名已存在");
        }

        List<Long> menuIds = packageMenuMapper.selectMenuIds(pkg.getId());
        String nickname = req.adminNickname() == null || req.adminNickname().isBlank() ? "租户管理员" : req.adminNickname().trim();
        // 种子数据与扩展初始化在同一事务、同一租户上下文里:扩展失败则整个租户回滚,不留半个租户
        TenantCreatedEvent created = TenantContext.runAs(tenant.getId(), () -> {
            long rootDeptId = seed(tenant, menuIds, username, nickname, password);
            TenantCreatedEvent event = new TenantCreatedEvent(tenant.getId(), tenant.getCode(), tenant.getName(),
                    pkg.getId(), username, rootDeptId);
            for (TenantInitializer initializer : initializers.orderedStream().toList()) {
                initializer.initialize(event);
            }
            return event;
        });

        AuditContext.bizId(tenant.getId());
        AuditContext.changes(AuditDiff.of(null, tenant));
        AuditContext.changes(AuditDiff.collection("admin", "初始管理员", List.of(), List.of(username)));
        // 事务提交后通知订阅方(外部系统建租户、发开通通知);监听器失败只记日志,不影响已提交的租户
        events.publishEvent(created);
        return new TenantCreateResp(view(tenant), username, generated ? password : null);
    }

    /** 在新租户的上下文里创建根部门、内置管理员角色及其菜单、初始管理员。 */
    private long seed(SysTenant tenant, Collection<Long> menuIds, String username, String nickname, String password) {
        long tenantId = tenant.getId();

        SysDept root = new SysDept();
        root.setParentId(0L);
        root.setAncestors(",");
        root.setName(tenant.getName());
        root.setSort(0);
        root.setStatus(0);
        deptMapper.insert(root);

        SysRole admin = new SysRole();
        admin.setCode(TenantAuthorizationSync.BUILTIN_ADMIN_ROLE_CODE);
        admin.setName("租户管理员");
        admin.setType(SysRole.TYPE_BUILTIN);
        admin.setDataScope(DataScopeGrant.ALL);
        admin.setSort(0);
        admin.setStatus(0);
        admin.setRemark("内置角色,不可删除;授权随租户套餐自动同步");
        roleMapper.insert(admin);
        sync.replaceMenus(tenantId, admin.getId(), menuIds);

        SysUser user = new SysUser();
        user.setUsername(username);
        user.setPassword(encoder.encode(password));
        user.setNickname(nickname);
        user.setDeptId(root.getId());
        user.setStatus(0);
        user.setMustChangePassword(1);
        user.setPasswordChangedAt(LocalDateTime.now(ZoneOffset.UTC));
        user.setFailedLoginCount(0);
        userMapper.insert(user);
        userRoleMapper.insert(tenantId, user.getId(), admin.getId());
        return root.getId();
    }

    // ------------------------------------------------------------------ 修改 / 状态 / 删除

    @Transactional
    public TenantResp update(Long id, TenantUpdateReq req) {
        PlatformGuard.requirePlatformTenant(PLATFORM_ONLY);
        SysTenant current = require(id);
        boolean platform = id == PlatformGuard.PLATFORM_TENANT_ID;
        requireValidMaxUsers(req.maxUsers());

        boolean packageChanged = !req.packageId().equals(current.getPackageId());
        if (platform) {
            if (packageChanged || req.status() != 0 || req.expireAt() != null) {
                throw new ShiException(CommonErrorCode.FORBIDDEN, "平台租户不能更换套餐、停用或设置到期时间");
            }
        } else if (packageChanged) {
            requireAssignablePackage(req.packageId());
        }
        String domain = blankToNull(req.domain());
        if (!Objects.equals(domain, current.getDomain())) {
            requireDomainFree(domain, id);
        }

        boolean availabilityChanged = !req.status().equals(current.getStatus())
                || !Objects.equals(req.expireAt(), current.getExpireAt());
        LambdaUpdateWrapper<SysTenant> changes = new LambdaUpdateWrapper<SysTenant>()
                .eq(SysTenant::getId, id)
                .set(SysTenant::getName, req.name().trim())
                .set(SysTenant::getPackageId, req.packageId())
                .set(SysTenant::getMaxUsers, req.maxUsers())
                .set(SysTenant::getStatus, req.status())
                .set(SysTenant::getDomain, domain)
                .set(SysTenant::getRemark, blankToNull(req.remark()))
                // 到期时间为空表示永久有效:必须显式写入 NULL(实体更新默认会跳过 null)
                .set(SysTenant::getExpireAt, req.expireAt());
        // 联系人、联系电话回显的是脱敏值:原样提交表示"不修改",否则会把真实值覆盖成 138****0000
        if (!isEcho(req.contactName(), current.getContactName(), MaskType.PARTIAL)) {
            changes.set(SysTenant::getContactName, blankToNull(req.contactName()));
        }
        if (!isEcho(req.contactPhone(), current.getContactPhone(), MaskType.MOBILE)) {
            changes.set(SysTenant::getContactPhone, blankToNull(req.contactPhone()));
        }
        applyChanges(current, changes);

        if (packageChanged) {
            // 授权先于版本号:内置管理员角色换成新套餐的全部菜单,其他角色超出新套餐的菜单被收回,然后推进租户权限版本
            sync.syncTenant(id, req.packageId());
        } else if (availabilityChanged) {
            // 停用或过期:在线用户下次请求重载时发现租户不可用,会话结束;恢复可用时同样刷新
            versions.bumpTenant(id);
        }
        SysTenant after = require(id);
        AuditContext.changes(AuditDiff.of(current, after));
        return view(after);
    }

    @Transactional
    public TenantResp setStatus(Long id, StatusReq req) {
        PlatformGuard.requirePlatformTenant(PLATFORM_ONLY);
        SysTenant current = require(id);
        if (id == PlatformGuard.PLATFORM_TENANT_ID && req.status() != 0) {
            throw new ShiException(CommonErrorCode.FORBIDDEN, "平台租户不能停用");
        }
        if (!req.status().equals(current.getStatus())) {
            applyChanges(current, new LambdaUpdateWrapper<SysTenant>()
                    .eq(SysTenant::getId, id).set(SysTenant::getStatus, req.status()));
            versions.bumpTenant(id);
        }
        SysTenant after = require(id);
        AuditContext.changes(AuditDiff.of(current, after));
        return view(after);
    }

    @Transactional
    public void delete(Long id) {
        PlatformGuard.requirePlatformTenant(PLATFORM_ONLY);
        SysTenant tenant = require(id);
        if (id == PlatformGuard.PLATFORM_TENANT_ID) {
            throw new ShiException(CommonErrorCode.FORBIDDEN, "平台租户不能删除");
        }
        tenantMapper.deleteById(id);
        // 该租户的在线用户下次请求重载时发现租户不存在,会话结束
        versions.bumpTenant(id);
        AuditContext.changes(AuditDiff.of(tenant, null));
    }

    // ------------------------------------------------------------------ 租户管理员找回

    /**
     * 租户的内置管理员列表(重置前先选人)。平台不能管理租户内的用户,这里只开放"内置管理员"这一个口子,
     * 并且和重置共用同一个权限点。
     */
    public List<TenantAdminResp> admins(Long id) {
        PlatformGuard.requirePlatformTenant(PLATFORM_ONLY);
        requireRecoverable(id);
        return builtinAdmins(id).stream()
                .map(u -> new TenantAdminResp(u.getId(), u.getUsername(), u.getNickname(), u.getStatus())).toList();
    }

    /**
     * 重置租户内置管理员的密码。这是平台越过租户隔离触碰租户内账号的唯一入口,所以收得很紧:
     * <ul>
     *   <li>只能重置持有内置管理员角色的账号,且账号必须启用(重置密码不能顺带"复活"被停用的账号);</li>
     *   <li>必须填写原因,连同租户、账号一起写入审计;密码本身只记"已变更";</li>
     *   <li>新密码必须在首次登录时修改;该账号的所有会话在提交后立即踢出;</li>
     *   <li>平台租户自己的账号不走这里(请在用户管理中操作)。</li>
     * </ul>
     */
    @Transactional
    public ResetPasswordResp resetAdminPassword(Long id, TenantAdminResetReq req) {
        PlatformGuard.requirePlatformTenant(PLATFORM_ONLY);
        SysTenant tenant = requireRecoverable(id);
        SysUser target = pickAdmin(builtinAdmins(id), req.userId());
        if (!Integer.valueOf(0).equals(target.getStatus())) {
            throw new ShiException(CommonErrorCode.CONFLICT, "管理员账号已停用,请先由租户内其他管理员启用");
        }

        boolean generated = req.newPassword() == null || req.newPassword().isBlank();
        String password = generated ? policy.generate(target.getUsername()) : req.newPassword();
        policy.validate(password, target.getUsername());
        TenantContext.runAs(id, () -> userMapper.resetPassword(target.getId(), encoder.encode(password),
                LocalDateTime.now(ZoneOffset.UTC)));
        versions.bumpUser(id, target.getId());
        AfterCommit.run(() -> sessions.kickAll(id, target.getId()));

        AuditContext.bizId(id);
        AuditContext.changes(List.of(
                new FieldChange("tenant", "租户", null, tenant.getCode(), Level.PUBLIC),
                new FieldChange("admin", "管理员账号", null, target.getUsername(), Level.INTERNAL),
                new FieldChange("reason", "重置原因", null, req.reason().trim(), Level.INTERNAL),
                FieldChange.restricted("password", "密码")));
        return new ResetPasswordResp(generated ? password : null);
    }

    private SysTenant requireRecoverable(Long id) {
        SysTenant tenant = require(id);
        if (id == PlatformGuard.PLATFORM_TENANT_ID) {
            throw new ShiException(CommonErrorCode.FORBIDDEN, "平台租户的账号请在用户管理中操作");
        }
        return tenant;
    }

    private List<SysUser> builtinAdmins(Long tenantId) {
        return TenantContext.runAs(tenantId, () -> userMapper.selectBuiltinAdmins(TenantAuthorizationSync.BUILTIN_ADMIN_ROLE_CODE));
    }

    private static SysUser pickAdmin(List<SysUser> admins, Long userId) {
        if (userId != null) {
            return admins.stream().filter(u -> u.getId().equals(userId)).findFirst()
                    .orElseThrow(() -> new ShiException(CommonErrorCode.NOT_FOUND, "该账号不是此租户的管理员"));
        }
        if (admins.isEmpty()) {
            throw new ShiException(CommonErrorCode.CONFLICT, "该租户没有管理员账号");
        }
        if (admins.size() > 1) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "该租户有多个管理员,请指定要重置的账号");
        }
        return admins.get(0);
    }

    // ------------------------------------------------------------------ 内部

    private SysTenant require(Long id) {
        SysTenant tenant = tenantMapper.selectById(id);
        if (tenant == null) {
            throw new ShiException(CommonErrorCode.NOT_FOUND);
        }
        return tenant;
    }

    /** 分配给普通租户的套餐:存在、启用,且不是平台内置套餐。 */
    private SysTenantPackage requireAssignablePackage(Long packageId) {
        SysTenantPackage pkg = packageMapper.selectById(packageId);
        if (pkg == null) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "套餐不存在");
        }
        if (pkg.getId() == PlatformGuard.PLATFORM_PACKAGE_ID) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "平台内置套餐只能用于平台租户");
        }
        if (!Integer.valueOf(0).equals(pkg.getStatus())) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "套餐「" + pkg.getName() + "」已停用,不能分配");
        }
        return pkg;
    }

    private static void requireValidMaxUsers(int maxUsers) {
        if (maxUsers == 0 || maxUsers < -1) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "账号上限必须是 -1(不限)或正整数");
        }
    }

    private void requireCodeFree(String code) {
        if (tenantMapper.exists(new LambdaQueryWrapper<SysTenant>().eq(SysTenant::getCode, code))) {
            throw new ShiException(CommonErrorCode.CONFLICT, "租户编码已存在");
        }
    }

    private void requireDomainFree(String domain, Long exceptId) {
        if (domain != null && tenantMapper.exists(new LambdaQueryWrapper<SysTenant>()
                .eq(SysTenant::getDomain, domain).ne(exceptId != null, SysTenant::getId, exceptId))) {
            throw new ShiException(CommonErrorCode.CONFLICT, "域名已被其他租户绑定");
        }
    }

    private TenantResp view(SysTenant tenant) {
        return convert.toResp(tenant, packageNames(List.of(tenant.getPackageId())).get(tenant.getPackageId()));
    }

    private Map<Long, String> packageNames(Collection<Long> packageIds) {
        if (packageIds.isEmpty()) {
            return Map.of();
        }
        return packageMapper.selectList(new LambdaQueryWrapper<SysTenantPackage>().in(SysTenantPackage::getId, packageIds))
                .stream().collect(Collectors.toMap(SysTenantPackage::getId, SysTenantPackage::getName));
    }

    /** 按 set 子句更新(其余字段保持不变),带乐观锁版本:读取之后被他人修改则冲突。 */
    private void applyChanges(SysTenant current, LambdaUpdateWrapper<SysTenant> changes) {
        SysTenant versionHolder = new SysTenant();
        versionHolder.setVersion(current.getVersion());
        int rows;
        try {
            rows = tenantMapper.update(versionHolder, changes);
        } catch (DuplicateKeyException e) {
            throw new ShiException(CommonErrorCode.CONFLICT, "域名已被其他租户绑定");
        }
        if (rows == 0) {
            throw new ShiException(CommonErrorCode.CONFLICT);
        }
    }

    /** 提交的值是否就是"当前值的脱敏展示"——即客户端把看到的脱敏值原样传了回来。 */
    private static boolean isEcho(String submitted, String current, MaskType type) {
        return submitted != null && current != null && submitted.equals(SensitiveDataMasker.mask(current, type));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
