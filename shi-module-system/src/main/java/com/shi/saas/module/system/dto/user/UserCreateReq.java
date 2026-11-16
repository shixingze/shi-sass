package com.shi.saas.module.system.dto.user;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 新增用户。密码由管理员设置,用户首次登录必须修改。
 * 密码长度上限在这里先卡住(防止超长输入进入哈希),具体强度由 PasswordPolicy 校验。
 */
public record UserCreateReq(
        @NotBlank @Size(min = 3, max = 64) @Pattern(regexp = "^[A-Za-z0-9_.@-]+$", message = "只能包含字母、数字、下划线、点、@ 和连字符") String username,
        @NotBlank @Size(max = 128) String password,
        @NotBlank @Size(max = 64) String nickname,
        @NotNull Long deptId,
        @Email @Size(max = 128) String email,
        @Pattern(regexp = "^[0-9+\\-() ]{5,32}$", message = "手机号格式不正确") String mobile,
        @Size(max = 255) String remark,
        @Size(max = 50) List<Long> roleIds) {
}
