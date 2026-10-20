package com.shi.saas.module.system.securitycheck;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.shi.saas.framework.dataclass.DataCipher;
import com.shi.saas.framework.securitycheck.CheckResult;
import com.shi.saas.framework.securitycheck.SecurityCheck;
import com.shi.saas.framework.securitycheck.SecurityCheckContributor;
import com.shi.saas.framework.securitycheck.Severity;
import com.shi.saas.module.system.entity.SysConfig;
import com.shi.saas.module.system.entity.SysUser;
import com.shi.saas.module.system.mapper.SysConfigMapper;
import com.shi.saas.module.system.mapper.SysUserMapper;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

/**
 * 需要查库的体检项。在调用体检的请求线程里执行,所以统计的是<b>当前租户</b>的数据
 * (租户拦截器自动生效)。
 */
@Component
public class SystemSecurityChecks implements SecurityCheckContributor {

    /** 账号被要求首次改密后,超过这个时间仍未改就算"遗留的初始口令"。 */
    static final Duration FIRST_LOGIN_GRACE = Duration.ofHours(24);

    private final SysUserMapper users;
    private final SysConfigMapper configs;
    private final DataCipher cipher;

    public SystemSecurityChecks(SysUserMapper users, SysConfigMapper configs, DataCipher cipher) {
        this.users = users;
        this.configs = configs;
        this.cipher = cipher;
    }

    @Override
    public List<SecurityCheck> checks() {
        return List.of(
                SecurityCheck.of("pending-password-change", "未完成首次改密的账号", Severity.HIGH, c -> pendingPasswordChange()),
                SecurityCheck.of("plaintext-sensitive-configs", "敏感参数的存储方式", Severity.HIGH, c -> plaintextSensitiveConfigs()));
    }

    private CheckResult pendingPasswordChange() {
        LocalDateTime cutoff = LocalDateTime.now(ZoneOffset.UTC).minus(FIRST_LOGIN_GRACE);
        long stale = users.selectCount(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getMustChangePassword, 1)
                .eq(SysUser::getStatus, 0)
                .lt(SysUser::getPasswordChangedAt, cutoff));
        if (stale > 0) {
            return CheckResult.fail(stale + " 个启用的账号被要求改密已超过 " + FIRST_LOGIN_GRACE.toHours() + " 小时仍未改,初始口令仍然有效",
                    "联系这些用户尽快登录改密,或停用/删除不再使用的账号(初始管理员尤其重要)");
        }
        return CheckResult.pass("没有超过 " + FIRST_LOGIN_GRACE.toHours() + " 小时仍未完成首次改密的启用账号");
    }

    private CheckResult plaintextSensitiveConfigs() {
        long plaintext = configs.selectCount(new LambdaQueryWrapper<SysConfig>()
                .eq(SysConfig::getSensitive, 1)
                .isNotNull(SysConfig::getConfigValue)
                .ne(SysConfig::getConfigValue, "")
                .notLikeRight(SysConfig::getConfigValue, DataCipher.PREFIX));
        if (plaintext == 0) {
            return CheckResult.pass("敏感参数均已加密存储");
        }
        String advice = cipher.configured()
                ? "在参数配置里重新保存这些参数(保持原值即可),保存时会加密"
                : "先配置数据加密密钥(SHI_DATA_KEYS_V1、SHI_DATA_ACTIVE_KEY),再重新保存这些参数";
        return CheckResult.fail(plaintext + " 个敏感参数以明文存储在数据库里", advice);
    }
}
