package com.shi.saas.module.system.dto.auth;

import jakarta.validation.constraints.Size;

/**
 * 修改个人资料。
 * <p>null 表示不修改;email / mobile 传空串表示清空。
 * 前端回显的是脱敏值(手机号形如 {@code 138****8000}),原样提交会被识别为"不修改"。
 * 因此格式校验放在 Service 里,只对"真正变更过的值"生效——否则脱敏回显值会被注解校验直接拒绝。
 */
public record ProfileUpdateReq(
        @Size(min = 1, max = 64) String nickname,
        @Size(max = 128) String email,
        @Size(max = 32) String mobile) {
}
