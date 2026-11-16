package com.shi.saas.module.system.dto.user;

import jakarta.validation.constraints.Size;

/** 重置密码。newPassword 为空则由系统生成随机密码(只在响应里返回这一次)。 */
public record ResetPasswordReq(@Size(max = 128) String newPassword) {
}
