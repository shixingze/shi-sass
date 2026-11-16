package com.shi.saas.module.system.dto.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 登录请求。长度上限同时是对恶意超长输入(哈希计算 DoS)的第一道防线。 */
public record LoginReq(
        @NotBlank @Size(max = 32) String tenantCode,
        @NotBlank @Size(max = 64) String username,
        @NotBlank @Size(max = 128) String password) {

    /** 避免密码被意外打印到日志。 */
    @Override
    public String toString() {
        return "LoginReq[tenantCode=" + tenantCode + ", username=" + username + ", password=***]";
    }
}
