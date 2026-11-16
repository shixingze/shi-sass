package com.shi.saas.module.system.dto.user;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 修改用户。null 表示不修改;email / mobile / remark 传空字符串表示清空。
 * 登录名不可修改;状态、角色、密码有各自的接口(权限点不同)。
 */
public record UserUpdateReq(
        @Size(min = 1, max = 64) String nickname,
        Long deptId,
        @Email @Size(max = 128) String email,
        @Pattern(regexp = "^$|^[0-9+\\-() ]{5,32}$", message = "手机号格式不正确") String mobile,
        @Size(max = 255) String remark) {
}
