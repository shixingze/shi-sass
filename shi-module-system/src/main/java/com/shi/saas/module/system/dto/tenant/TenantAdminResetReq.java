package com.shi.saas.module.system.dto.tenant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 重置租户管理员密码。reason 必填并写入审计(谁、因为什么、重置了哪个租户的哪个账号)。
 * userId:租户有多个管理员时指定;只有一个时可省略。newPassword 为空则由系统生成随机密码(只在响应里返回一次)。
 */
public record TenantAdminResetReq(
        Long userId,
        @NotBlank @Size(min = 4, max = 200) String reason,
        @Size(max = 128) String newPassword) {
}
