package com.shi.saas.module.system.service;

import com.shi.saas.module.system.dto.user.UserSensitiveResp;
import com.shi.saas.framework.audit.FieldChange;
import com.shi.saas.framework.audit.AuditDiff;
import com.shi.saas.framework.audit.AuditContext;
import com.shi.saas.framework.dataclass.MaskType;
import com.shi.saas.framework.dataclass.SensitiveDataMasker;
import com.shi.saas.module.system.policy.PasswordPolicy;
import com.shi.saas.module.system.policy.GrantGuard;
import com.shi.saas.common.util.Like;
import com.shi.saas.framework.security.CurrentUser;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.PageResult;
import com.shi.saas.common.api.ShiException;
import com.shi.saas.framework.security.PermissionVersionService;
import com.shi.saas.framework.security.SessionLoginSupport;
import com.shi.saas.framework.security.ShiPrincipal;
import com.shi.saas.framework.tx.AfterCommit;
import com.shi.saas.module.system.convert.UserConvert;
import com.shi.saas.module.system.dto.user.ForceLogoutResp;
import com.shi.saas.module.system.dto.user.ResetPasswordReq;
import com.shi.saas.module.system.dto.user.ResetPasswordResp;
import com.shi.saas.module.system.dto.role.RoleBrief;
import com.shi.saas.module.system.dto.user.UserCreateReq;
import com.shi.saas.module.system.dto.user.UserQuery;
import com.shi.saas.module.system.dto.user.UserResp;
import com.shi.saas.module.system.dto.user.UserUpdateReq;
import com.shi.saas.module.system.entity.SysRole;
import com.shi.saas.module.system.entity.SysTenant;
import com.shi.saas.module.system.entity.SysUser;
import com.shi.saas.module.system.mapper.SysDeptMapper;
import com.shi.saas.module.system.mapper.SysRoleMapper;
import com.shi.saas.module.system.mapper.SysTenantMapper;
import com.shi.saas.module.system.mapper.SysUserMapper;
import com.shi.saas.module.system.mapper.UserRoleMapper;
import com.shi.saas.module.system.api.event.UserCreatedEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * 用户管理。安全要点:
 * <ul>
 *   <li>查询与按 id 访问都经过数据范围,范围外的用户表现为"不存在"(防 IDOR);</li>
 *   <li>所有改动类操作先经过 {@link GrantGuard}:不能管理权限高于自己的用户,不能分配超出自己权限的角色;</li>
 *   <li>不能停用、删除、重置自己,也不能改自己的角色和部门(防自我锁死与自我提权);</li>
 *   <li>停用、删除、重置密码、改角色之后,在线会话立即失效或权限立即重载(事务提交后执行)。</li>
 * </ul>
 */
@Service
public class UserService {

    private final SysUserMapper userMapper;
    private final UserRoleMapper userRoleMapper;
    private final SysRoleMapper roleMapper;
    private final SysDeptMapper deptMapper;
    private final SysTenantMapper tenantMapper;
    private final PasswordEncoder encoder;
    private final PasswordPolicy policy;
    private final GrantGuard guard;
    private final PermissionVersionService versions;
    private final SessionLoginSupport sessions;
    private final UserConvert convert;
    private final ApplicationEventPublisher events;

    public UserService(SysUserMapper userMapper, UserRoleMapper userRoleMapper, SysRoleMapper roleMapper,
                       SysDeptMapper deptMapper, SysTenantMapper tenantMapper, PasswordEncoder encoder,
                       PasswordPolicy policy, GrantGuard guard, PermissionVersionService versions,
                       SessionLoginSupport sessions, UserConvert convert, ApplicationEventPublisher events) {
        this.userMapper = userMapper;
        this.userRoleMapper = userRoleMapper;
        this.roleMapper = roleMapper;
        this.deptMapper = deptMapper;
        this.tenantMapper = tenantMapper;
        this.encoder = encoder;
        this.policy = policy;
        this.guard = guard;
        this.versions = versions;
        this.sessions = sessions;
        this.convert = convert;
        this.events = events;
    }

    // ------------------------------------------------------------------ 查询

    public PageResult<UserResp> page(UserQuery query) {
        Page<SysUser> page = Page.of(query.page(), query.size());
        userMapper.selectVisiblePage(page,
                new SysUserMapper.UserFilter(Like.escape(query.keyword()), query.deptId(), query.status()));
        List<SysUser> records = page.getRecords();

        // 一次查出这一页所有用户的角色,避免 N+1
        Map<Long, List<Long>> roleIdsByUser = new HashMap<>();
        Set<Long> allRoleIds = new HashSet<>();
        if (!records.isEmpty()) {
            for (UserRoleMapper.UserRoleRow row : userRoleMapper.selectByUserIds(
                    records.stream().map(SysUser::getId).toList())) {
                roleIdsByUser.computeIfAbsent(row.getUserId(), k -> new ArrayList<>()).add(row.getRoleId());
                allRoleIds.add(row.getRoleId());
            }
        }
        Map<Long, RoleBrief> briefs = briefs(allRoleIds).stream().collect(Collectors.toMap(RoleBrief::id, b -> b));
        List<UserResp> list = records.stream()
                .map(u -> convert.toResp(u, roleIdsByUser.getOrDefault(u.getId(), List.of()).stream()
                        .map(briefs::get).filter(b -> b != null).toList()))
                .toList();
        return new PageResult<>(list, page.getTotal(), page.getCurrent(), page.getSize());
    }

    public UserResp get(Long id) {
        return view(requireVisible(id));
    }

    /** 联系方式明文。仅供「查看敏感信息」接口使用:调用方负责 {@code UnmaskContext.allow()} 与审计。 */
    public UserSensitiveResp sensitive(Long id) {
        SysUser user = requireVisible(id);
        return new UserSensitiveResp(user.getId(), user.getEmail(), user.getMobile());
    }

    // ------------------------------------------------------------------ 新增 / 修改 / 删除

    @Transactional
    public UserResp create(UserCreateReq req) {
        ShiPrincipal operator = CurrentUser.require();
        requireCapacity(operator.tenantId());
        requireDeptVisible(req.deptId());
        List<SysRole> roles = loadRoles(req.roleIds());
        roles.forEach(role -> requireAssignable(role));
        policy.validate(req.password(), req.username());

        SysUser user = new SysUser();
        user.setUsername(req.username().trim());
        user.setPassword(encoder.encode(req.password()));
        user.setNickname(req.nickname().trim());
        user.setDeptId(req.deptId());
        user.setEmail(blankToNull(req.email()));
        user.setMobile(blankToNull(req.mobile()));
        user.setRemark(blankToNull(req.remark()));
        user.setStatus(0);
        user.setMustChangePassword(1);
        user.setPasswordChangedAt(LocalDateTime.now(ZoneOffset.UTC));
        user.setFailedLoginCount(0);
        userMapper.insert(user);

        replaceRoles(user.getId(), roles.stream().map(SysRole::getId).toList());
        AuditContext.bizId(user.getId());
        AuditContext.changes(AuditDiff.of(null, user));
        AuditContext.changes(AuditDiff.collection("roles", "角色", List.of(), roles.stream().map(SysRole::getCode).toList()));
        // 事务提交后通知订阅方(外部通讯录同步、初始密码通知)
        events.publishEvent(new UserCreatedEvent(operator.tenantId(), user.getId(), user.getUsername(),
                user.getNickname(), user.getDeptId()));
        return view(requireVisible(user.getId()));
    }

    @Transactional
    public UserResp update(Long id, UserUpdateReq req) {
        SysUser user = requireVisible(id);
        boolean self = isSelf(id);
        if (!self) {
            guard.requireUserManageable(id);
        }
        boolean deptChanged = req.deptId() != null && !req.deptId().equals(user.getDeptId());
        if (deptChanged) {
            // 自己换部门会改变自己的数据范围,属于自我提权
            rejectSelf(id, "调整所属部门");
            requireDeptVisible(req.deptId());
        }

        LambdaUpdateWrapper<SysUser> changes = new LambdaUpdateWrapper<SysUser>().eq(SysUser::getId, id);
        boolean any = false;
        if (req.nickname() != null) {
            changes.set(SysUser::getNickname, req.nickname().trim());
            any = true;
        }
        if (deptChanged) {
            changes.set(SysUser::getDeptId, req.deptId());
            any = true;
        }
        // 前端回显的是脱敏值:原样提交表示"不修改",否则会把真实邮箱覆盖成 a***@x.com
        if (req.email() != null && !isEcho(req.email(), user.getEmail(), MaskType.EMAIL)) {
            changes.set(SysUser::getEmail, blankToNull(req.email()));
            any = true;
        }
        if (req.mobile() != null) {
            changes.set(SysUser::getMobile, blankToNull(req.mobile()));
            any = true;
        }
        if (req.remark() != null) {
            changes.set(SysUser::getRemark, blankToNull(req.remark()));
            any = true;
        }
        if (any) {
            SysUser versionHolder = new SysUser();
            versionHolder.setVersion(user.getVersion());
            if (userMapper.update(versionHolder, changes) == 0) {
                throw new ShiException(CommonErrorCode.CONFLICT);
            }
        }
        if (deptChanged) {
            // 部门决定数据范围的计算结果,在线的该用户下次请求就按新部门重载
            versions.bumpUser(user.getTenantId(), id);
        }
        return auditedView(user);
    }

    @Transactional
    public void delete(Long id) {
        SysUser user = requireVisible(id);
        rejectSelf(id, "执行删除");
        guard.requireUserManageable(id);
        userMapper.deleteById(id);
        userRoleMapper.deleteByUserId(id);
        invalidateSessions(user.getTenantId(), id);
        AuditContext.changes(AuditDiff.of(user, null));
    }

    // ------------------------------------------------------------------ 状态 / 密码 / 角色 / 会话

    @Transactional
    public UserResp setStatus(Long id, int status) {
        SysUser user = requireVisible(id);
        rejectSelf(id, "修改启用状态");
        guard.requireUserManageable(id);
        patch(user, change -> change.setStatus(status));
        if (status != 0) {
            invalidateSessions(user.getTenantId(), id);
        }
        return auditedView(user);
    }

    @Transactional
    public ResetPasswordResp resetPassword(Long id, ResetPasswordReq req) {
        SysUser user = requireVisible(id);
        rejectSelf(id, "重置密码(请使用修改密码)");
        guard.requireUserManageable(id);

        boolean generated = req.newPassword() == null || req.newPassword().isBlank();
        String password = generated ? policy.generate(user.getUsername()) : req.newPassword();
        policy.validate(password, user.getUsername());
        userMapper.resetPassword(id, encoder.encode(password), LocalDateTime.now(ZoneOffset.UTC));
        invalidateSessions(user.getTenantId(), id);
        AuditContext.changes(List.of(FieldChange.restricted("password", "密码")));
        return new ResetPasswordResp(generated ? password : null);
    }

    @Transactional
    public void unlock(Long id) {
        SysUser before = requireVisible(id);
        guard.requireUserManageable(id);
        userMapper.unlock(id);
        AuditContext.changes(AuditDiff.of(before, requireVisible(id)));
    }

    @Transactional
    public UserResp assignRoles(Long id, Collection<Long> roleIds) {
        SysUser user = requireVisible(id);
        rejectSelf(id, "分配角色");
        guard.requireUserManageable(id);

        List<SysRole> wanted = loadRoles(roleIds);
        Set<Long> current = new HashSet<>(userRoleMapper.selectRoleIds(id));
        // 只校验新增的角色:移除角色是降权,保持不变的角色不受影响
        wanted.stream().filter(role -> !current.contains(role.getId())).forEach(this::requireAssignable);

        List<String> before = roleCodes(current);
        replaceRoles(id, wanted.stream().map(SysRole::getId).toList());
        versions.bumpUser(user.getTenantId(), id);
        AuditContext.changes(AuditDiff.collection("roles", "角色", before, wanted.stream().map(SysRole::getCode).toList()));
        return view(requireVisible(id));
    }

    public ForceLogoutResp forceLogout(Long id) {
        SysUser user = requireVisible(id);
        rejectSelf(id, "强制下线(请使用退出登录)");
        guard.requireUserManageable(id);
        return new ForceLogoutResp(sessions.kickAll(user.getTenantId(), id));
    }

    // ------------------------------------------------------------------ 内部

    private SysUser requireVisible(Long id) {
        SysUser user = userMapper.selectVisibleById(id);
        if (user == null) {
            throw new ShiException(CommonErrorCode.NOT_FOUND);
        }
        return user;
    }

    /** 重新读取并记录相对 before 的字段变更(before 必须是未被修改过的快照)。 */
    private UserResp auditedView(SysUser before) {
        SysUser after = requireVisible(before.getId());
        AuditContext.changes(AuditDiff.of(before, after));
        return view(after);
    }

    private List<String> roleCodes(Collection<Long> roleIds) {
        if (roleIds.isEmpty()) {
            return List.of();
        }
        return roleMapper.selectList(new LambdaQueryWrapper<SysRole>().in(SysRole::getId, roleIds))
                .stream().map(SysRole::getCode).toList();
    }

    private void requireDeptVisible(Long deptId) {
        if (deptMapper.selectVisibleById(deptId) == null) {
            throw new ShiException(CommonErrorCode.NOT_FOUND, "部门不存在");
        }
    }

    private void requireCapacity(long tenantId) {
        SysTenant tenant = tenantMapper.selectById(tenantId);
        if (tenant != null && tenant.getMaxUsers() != null && tenant.getMaxUsers() >= 0
                && userMapper.selectCount(null) >= tenant.getMaxUsers()) {
            throw new ShiException(CommonErrorCode.CONFLICT, "账号数量已达上限(" + tenant.getMaxUsers() + ")");
        }
    }

    /** 要分配的角色必须启用,且其权限、数据范围不超出操作者。 */
    private void requireAssignable(SysRole role) {
        if (!Integer.valueOf(0).equals(role.getStatus())) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "角色「" + role.getName() + "」已停用,不能分配");
        }
        guard.requireRoleWithinOperator(role);
    }

    private List<SysRole> loadRoles(Collection<Long> roleIds) {
        Set<Long> distinct = roleIds == null ? Set.of() : new LinkedHashSet<>(roleIds);
        if (distinct.isEmpty()) {
            return List.of();
        }
        List<SysRole> roles = roleMapper.selectList(new LambdaQueryWrapper<SysRole>().in(SysRole::getId, distinct));
        if (roles.size() != distinct.size()) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "包含不存在的角色");
        }
        return roles;
    }

    private void replaceRoles(Long userId, List<Long> roleIds) {
        long tenantId = CurrentUser.require().tenantId();
        userRoleMapper.deleteByUserId(userId);
        if (!roleIds.isEmpty()) {
            userRoleMapper.insertBatch(tenantId, userId, roleIds);
        }
    }

    /** 停用、删除、重置密码后:权限版本推进(兜底)并在提交后踢出该用户所有会话。 */
    private void invalidateSessions(long tenantId, long userId) {
        versions.bumpUser(tenantId, userId);
        AfterCommit.run(() -> sessions.kickAll(tenantId, userId));
    }

    /** 只更新指定字段(其余保持不变,避免把读到的旧值写回去覆盖并发的登录失败计数)。 */
    private void patch(SysUser current, Consumer<SysUser> change) {
        SysUser patch = new SysUser();
        patch.setId(current.getId());
        patch.setVersion(current.getVersion());
        change.accept(patch);
        if (userMapper.updateById(patch) == 0) {
            throw new ShiException(CommonErrorCode.CONFLICT);
        }
    }

    private UserResp view(SysUser user) {
        return convert.toResp(user, briefs(userRoleMapper.selectRoleIds(user.getId())));
    }

    private List<RoleBrief> briefs(Collection<Long> roleIds) {
        if (roleIds.isEmpty()) {
            return List.of();
        }
        return roleMapper.selectList(new LambdaQueryWrapper<SysRole>().in(SysRole::getId, roleIds))
                .stream().map(convert::toBrief).toList();
    }

    /** 停用、删除、重置密码、改角色、换部门等不允许对自己执行:避免自我锁死或自我提权。 */
    private static void rejectSelf(Long targetUserId, String action) {
        if (CurrentUser.require().userId() == targetUserId) {
            throw new ShiException(CommonErrorCode.FORBIDDEN, "不能对自己" + action);
        }
    }

    private static boolean isSelf(Long id) {
        return CurrentUser.require().userId() == id;
    }

    /** 提交的值是否就是"当前值的脱敏展示"——即客户端把看到的脱敏值原样传了回来。 */
    private static boolean isEcho(String submitted, String current, MaskType type) {
        return SensitiveDataMasker.isMaskedEcho(submitted, current, type);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
