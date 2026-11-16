package com.shi.saas.module.system.dto.auth;

import com.shi.saas.framework.dataclass.DataClass;
import com.shi.saas.framework.dataclass.Level;
import com.shi.saas.framework.dataclass.MaskType;

import java.time.LocalDateTime;

/**
 * 当前登录用户的个人资料。
 * <p>账号、租户、部门只读;邮箱与手机号按数据分级脱敏输出(用户维护自己的资料不需要「查看明文」权限)。
 * avatar 是头像文件的 ID(没有头像时为空),前端用 {@code /api/v1/auth/avatar?v=<id>} 取图。
 */
public record ProfileResp(
        Long userId,
        String username,
        String nickname,
        String avatar,
        @DataClass(value = Level.CONFIDENTIAL, mask = MaskType.EMAIL, label = "邮箱") String email,
        @DataClass(value = Level.RESTRICTED, mask = MaskType.MOBILE, label = "手机号") String mobile,
        String tenantName,
        String deptName,
        LocalDateTime lastLoginAt) {
}
