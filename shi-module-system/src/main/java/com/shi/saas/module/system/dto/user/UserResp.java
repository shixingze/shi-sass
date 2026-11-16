package com.shi.saas.module.system.dto.user;

import com.shi.saas.framework.dataclass.MaskType;
import com.shi.saas.framework.dataclass.Level;
import com.shi.saas.framework.dataclass.DataClass;
import com.shi.saas.module.system.dto.role.RoleBrief;
import java.time.LocalDateTime;
import java.util.List;

/** 用户信息。不含密码哈希。 */
public record UserResp(
        Long id,
        Long deptId,
        String username,
        String nickname,
        @DataClass(value = Level.CONFIDENTIAL, mask = MaskType.EMAIL, label = "邮箱") String email,
        @DataClass(value = Level.RESTRICTED, mask = MaskType.MOBILE, label = "手机号") String mobile,
        String avatar,
        Integer status,
        boolean mustChangePassword,
        LocalDateTime lockedUntil,
        LocalDateTime lastLoginAt,
        String lastLoginIp,
        String remark,
        LocalDateTime createdAt,
        List<RoleBrief> roles) {
}
