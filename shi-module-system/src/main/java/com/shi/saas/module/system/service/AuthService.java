package com.shi.saas.module.system.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.shi.saas.framework.audit.AuditContext;
import com.shi.saas.framework.audit.AuditDiff;
import com.shi.saas.framework.audit.FieldChange;
import com.shi.saas.framework.dataclass.MaskType;
import com.shi.saas.framework.dataclass.SensitiveDataMasker;
import com.shi.saas.framework.storage.FileTypes;
import com.shi.saas.framework.tx.AfterCommit;
import com.shi.saas.module.system.policy.PasswordPolicy;
import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.ShiException;
import com.shi.saas.framework.security.CurrentUser;
import com.shi.saas.framework.security.LoginRateLimiter;
import com.shi.saas.framework.security.SessionLoginSupport;
import com.shi.saas.framework.security.ShiPrincipal;
import com.shi.saas.module.system.dto.auth.ChangePasswordReq;
import com.shi.saas.module.system.dto.file.FileContent;
import com.shi.saas.module.system.dto.file.FileResp;
import com.shi.saas.module.system.dto.auth.MeResp;
import com.shi.saas.module.system.dto.auth.ProfileResp;
import com.shi.saas.module.system.dto.auth.ProfileUpdateReq;
import com.shi.saas.module.system.entity.SysDept;
import com.shi.saas.module.system.entity.SysTenant;
import com.shi.saas.module.system.entity.SysUser;
import com.shi.saas.module.system.mapper.SysDeptMapper;
import com.shi.saas.module.system.mapper.SysTenantMapper;
import com.shi.saas.module.system.mapper.SysUserMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.regex.Pattern;

/** 已登录用户的账号操作:查看自己、个人资料、头像、改密、登出。 */
@Slf4j
@Service
public class AuthService {

    private static final int PASSWORD_ATTEMPTS = 5;
    private static final Duration PASSWORD_WINDOW = Duration.ofMinutes(15);
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final Pattern MOBILE = Pattern.compile("^[0-9+\\-() ]{5,32}$");

    /** 头像只接受位图格式:svg 可以在浏览器里执行脚本,不放进头像白名单。 */
    private static final Set<String> AVATAR_EXTENSIONS = Set.of("jpg", "jpeg", "png", "gif", "webp");
    private static final long AVATAR_MAX_BYTES = 2L * 1024 * 1024;
    private static final String AVATAR_BIZ_TYPE = "avatar";

    private final SysUserMapper userMapper;
    private final SysDeptMapper deptMapper;
    private final SysTenantMapper tenantMapper;
    private final PasswordEncoder encoder;
    private final PasswordPolicy policy;
    private final LoginRateLimiter limiter;
    private final SessionLoginSupport sessionSupport;
    private final MeAssembler meAssembler;
    private final FileService fileService;

    public AuthService(SysUserMapper userMapper, SysDeptMapper deptMapper, SysTenantMapper tenantMapper,
                       PasswordEncoder encoder, PasswordPolicy policy, LoginRateLimiter limiter,
                       SessionLoginSupport sessionSupport, MeAssembler meAssembler, FileService fileService) {
        this.userMapper = userMapper;
        this.deptMapper = deptMapper;
        this.tenantMapper = tenantMapper;
        this.encoder = encoder;
        this.policy = policy;
        this.limiter = limiter;
        this.sessionSupport = sessionSupport;
        this.meAssembler = meAssembler;
        this.fileService = fileService;
    }

    public MeResp me() {
        return meAssembler.assemble(requirePrincipal());
    }

    // ------------------------------------------------------------------ 个人资料

    public ProfileResp profile() {
        ShiPrincipal principal = requirePrincipal();
        return profile(requireSelf(principal), principal);
    }

    /**
     * 修改个人资料。只允许改昵称、邮箱、手机号:
     * <ul>
     *   <li>账号、租户、部门、角色不在自助范围内(改部门会改变数据范围,属于提权);</li>
     *   <li>邮箱、手机号回显的是脱敏值,原样提交表示不修改,避免把真实值覆盖成星号;</li>
     *   <li>昵称变化后同步刷新会话里的主体,顶栏不必重新登录就能显示新名字;</li>
     *   <li>字段级变更写审计:昵称明文,邮箱脱敏,手机号只记"已变更"。</li>
     * </ul>
     */
    @Transactional
    public ProfileResp updateProfile(ProfileUpdateReq req, HttpServletRequest request, HttpServletResponse response) {
        ShiPrincipal principal = requirePrincipal();
        SysUser user = requireSelf(principal);
        if (req.nickname() != null && req.nickname().isBlank()) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "昵称不能为空");
        }

        boolean nicknameChanged = req.nickname() != null && !req.nickname().trim().equals(user.getNickname());
        String email = req.email() == null ? null : req.email().trim();
        String mobile = req.mobile() == null ? null : req.mobile().trim();
        boolean emailChanged = email != null
                && !SensitiveDataMasker.isMaskedEcho(email, user.getEmail(), MaskType.EMAIL);
        boolean mobileChanged = mobile != null
                && !SensitiveDataMasker.isMaskedEcho(mobile, user.getMobile(), MaskType.MOBILE);

        // 只校验真正变更过的值:脱敏回显值带着 * ,不应走到格式校验
        if (emailChanged && !email.isEmpty() && !EMAIL.matcher(email).matches()) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "邮箱格式不正确");
        }
        if (mobileChanged && !mobile.isEmpty() && !MOBILE.matcher(mobile).matches()) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "手机号格式不正确");
        }

        if (nicknameChanged || emailChanged || mobileChanged) {
            LambdaUpdateWrapper<SysUser> changes = new LambdaUpdateWrapper<SysUser>().eq(SysUser::getId, user.getId());
            if (nicknameChanged) {
                changes.set(SysUser::getNickname, req.nickname().trim());
            }
            if (emailChanged) {
                changes.set(SysUser::getEmail, blankToNull(email));
            }
            if (mobileChanged) {
                changes.set(SysUser::getMobile, blankToNull(mobile));
            }
            SysUser versionHolder = new SysUser();
            versionHolder.setVersion(user.getVersion());
            if (userMapper.update(versionHolder, changes) == 0) {
                throw new ShiException(CommonErrorCode.CONFLICT);
            }
            SysUser after = requireSelf(principal);
            AuditContext.bizId(after.getId());
            AuditContext.changes(AuditDiff.of(user, after));
            if (nicknameChanged) {
                ShiPrincipal updated = principal.withProfile(after.getNickname(), after.getDeptId());
                AfterCommit.run(() -> sessionSupport.update(updated, request, response));
            }
            return profile(after, principal);
        }
        return profile(user, principal);
    }

    // ------------------------------------------------------------------ 头像

    /**
     * 更换头像。图片格式与大小在这里再收紧一次(文件模块的白名单更宽);
     * 内容仍由 FileStorage 做魔数校验。上传成功后旧头像在事务提交后删除。
     */
    @Transactional
    public ProfileResp changeAvatar(MultipartFile file) {
        ShiPrincipal principal = requirePrincipal();
        SysUser user = requireSelf(principal);
        if (file == null || file.isEmpty()) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "请选择头像图片");
        }
        String extension = FileTypes.extensionOf(file.getOriginalFilename())
                .orElseThrow(() -> new ShiException(CommonErrorCode.UNSUPPORTED_MEDIA_TYPE,
                        "头像只支持 JPG、PNG、GIF、WebP"));
        if (!AVATAR_EXTENSIONS.contains(extension)) {
            throw new ShiException(CommonErrorCode.UNSUPPORTED_MEDIA_TYPE, "头像只支持 JPG、PNG、GIF、WebP");
        }
        if (file.getSize() > AVATAR_MAX_BYTES) {
            throw new ShiException(CommonErrorCode.PAYLOAD_TOO_LARGE, "头像不能超过 2MB");
        }

        FileResp stored = fileService.store(file, AVATAR_BIZ_TYPE, String.valueOf(user.getId()), "头像");
        try {
            if (!stored.contentType().startsWith("image/")) {
                throw new ShiException(CommonErrorCode.UNSUPPORTED_MEDIA_TYPE, "头像只支持图片格式");
            }
            // multipart 上报的大小不可全信,以实际写入的字节数为准
            if (stored.sizeBytes() > AVATAR_MAX_BYTES) {
                throw new ShiException(CommonErrorCode.PAYLOAD_TOO_LARGE, "头像不能超过 2MB");
            }
            updateAvatar(user, String.valueOf(stored.id()));
        } catch (RuntimeException e) {
            // 同事务内失败:立即回收刚写入的内容,不依赖事务提交
            fileService.discardNow(stored.id());
            throw e;
        }

        SysUser after = requireSelf(principal);
        AuditContext.bizId(after.getId());
        AuditContext.changes(AuditDiff.of(user, after));
        String previous = user.getAvatar();
        if (previous != null && !previous.isBlank() && !previous.equals(after.getAvatar())) {
            AfterCommit.run(() -> discardAvatarFile(previous));
        }
        return profile(after, principal);
    }

    /** 移除头像,界面回退到昵称首字母。 */
    @Transactional
    public ProfileResp removeAvatar() {
        ShiPrincipal principal = requirePrincipal();
        SysUser user = requireSelf(principal);
        String previous = user.getAvatar();
        if (previous == null || previous.isBlank()) {
            return profile(user, principal);
        }
        updateAvatar(user, null);
        SysUser after = requireSelf(principal);
        AuditContext.bizId(after.getId());
        AuditContext.changes(AuditDiff.of(user, after));
        AfterCommit.run(() -> discardAvatarFile(previous));
        return profile(after, principal);
    }

    /** 当前用户的头像内容;文件必须确实是以该用户为业务对象的头像,防止拿文件 ID 越权读别的文件。 */
    public FileContent openAvatar() {
        ShiPrincipal principal = requirePrincipal();
        SysUser user = requireSelf(principal);
        String avatar = user.getAvatar();
        if (avatar == null || avatar.isBlank()) {
            throw new ShiException(CommonErrorCode.NOT_FOUND, "尚未设置头像");
        }
        long fileId;
        try {
            fileId = Long.parseLong(avatar);
        } catch (NumberFormatException e) {
            throw new ShiException(CommonErrorCode.NOT_FOUND, "头像不存在");
        }
        FileContent content = fileService.open(fileId);
        if (!AVATAR_BIZ_TYPE.equals(content.file().bizType())
                || !String.valueOf(user.getId()).equals(content.file().bizId())) {
            throw new ShiException(CommonErrorCode.FORBIDDEN, "头像文件不属于当前用户");
        }
        return content;
    }

    public void logout(HttpServletRequest request, HttpServletResponse response) {
        sessionSupport.logout(request, response);
    }

    /**
     * 修改密码。成功后:踢出该用户的其他所有会话,当前会话换新 ID 并清除"必须改密"标记。
     * 校验原密码的次数同样受限流保护,防止拿到会话的人借此爆破原密码。
     */
    public void changePassword(ChangePasswordReq req, HttpServletRequest request, HttpServletResponse response) {
        ShiPrincipal principal = requirePrincipal();
        String limitKey = "pwd:" + principal.getName();
        if (!limiter.tryAcquire(limitKey, PASSWORD_ATTEMPTS, PASSWORD_WINDOW)) {
            throw new ShiException(CommonErrorCode.TOO_MANY_REQUESTS);
        }

        SysUser user = userMapper.selectById(principal.userId());
        if (user == null || !Integer.valueOf(0).equals(user.getStatus())) {
            throw new ShiException(CommonErrorCode.UNAUTHORIZED);
        }
        if (!encoder.matches(req.oldPassword(), user.getPassword())) {
            // 不用 LOGIN_FAILED(401):前端会把 401 当作"已登出"
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "原密码错误");
        }
        policy.validate(req.newPassword(), principal.username());
        if (encoder.matches(req.newPassword(), user.getPassword())) {
            throw new ShiException(CommonErrorCode.WEAK_PASSWORD, "新密码不能与原密码相同");
        }

        userMapper.updatePassword(user.getId(), encoder.encode(req.newPassword()), LocalDateTime.now(ZoneOffset.UTC));
        limiter.reset(limitKey);
        AuditContext.bizId(user.getId());
        AuditContext.changes(java.util.List.of(FieldChange.restricted("password", "密码")));

        // 顺序:先按当前会话 ID 踢掉其他会话,再刷新(刷新会换 Session ID)
        sessionSupport.kickOthers(principal, request.getSession().getId());
        sessionSupport.refresh(principal.withMustChangePassword(false), request, response);
    }

    private static ShiPrincipal requirePrincipal() {
        return CurrentUser.principal().orElseThrow(() -> new ShiException(CommonErrorCode.UNAUTHORIZED));
    }

    /** 取当前会话对应的用户行;租户条件由拦截器追加,账号停用按未登录处理。 */
    private SysUser requireSelf(ShiPrincipal principal) {
        SysUser user = userMapper.selectById(principal.userId());
        if (user == null || !Integer.valueOf(0).equals(user.getStatus())) {
            throw new ShiException(CommonErrorCode.UNAUTHORIZED);
        }
        return user;
    }

    private ProfileResp profile(SysUser user, ShiPrincipal principal) {
        SysTenant tenant = tenantMapper.selectById(principal.tenantId());
        SysDept dept = user.getDeptId() == null ? null : deptMapper.selectById(user.getDeptId());
        return new ProfileResp(
                user.getId(),
                user.getUsername(),
                user.getNickname(),
                user.getAvatar(),
                user.getEmail(),
                user.getMobile(),
                tenant == null ? null : tenant.getName(),
                dept == null ? null : dept.getName(),
                user.getLastLoginAt());
    }

    private void updateAvatar(SysUser user, String avatar) {
        LambdaUpdateWrapper<SysUser> changes = new LambdaUpdateWrapper<SysUser>()
                .eq(SysUser::getId, user.getId())
                .set(SysUser::getAvatar, avatar);
        SysUser versionHolder = new SysUser();
        versionHolder.setVersion(user.getVersion());
        if (userMapper.update(versionHolder, changes) == 0) {
            throw new ShiException(CommonErrorCode.CONFLICT);
        }
    }

    /** 删除头像文件;失败只记日志,不影响资料本身已经保存的结果。 */
    private void discardAvatarFile(String avatar) {
        try {
            fileService.delete(Long.parseLong(avatar));
        } catch (RuntimeException e) {
            log.warn("头像文件清理失败 avatar={}", avatar, e);
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
