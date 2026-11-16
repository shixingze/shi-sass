package com.shi.saas.module.system.dto.tenant;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

/**
 * 新增租户。同时创建:根部门、内置租户管理员角色(菜单 = 套餐全部菜单,数据范围全部)、初始管理员账号。
 * 初始管理员首次登录必须修改密码;不提供 adminPassword 时系统生成随机密码,只在响应里返回一次。
 * expireAt 是 UTC 时间,不提供表示永久有效;maxUsers 不提供表示不限。
 */
public record TenantCreateReq(
        @NotBlank @Size(min = 2, max = 32) @Pattern(regexp = "^[A-Za-z][A-Za-z0-9_-]*$", message = "编码以字母开头,只能包含字母、数字、下划线和连字符") String code,
        @NotBlank @Size(max = 64) String name,
        @NotNull Long packageId,
        @Size(max = 64) String contactName,
        @Pattern(regexp = "^[0-9+\\-() ]{5,32}$", message = "联系电话格式不正确") String contactPhone,
        @Size(max = 128) @Pattern(regexp = "^[A-Za-z0-9]([A-Za-z0-9.-]*[A-Za-z0-9])?$", message = "域名格式不正确") String domain,
        @Min(-1) Integer maxUsers,
        LocalDateTime expireAt,
        @Size(max = 255) String remark,
        @NotBlank @Size(min = 3, max = 64) @Pattern(regexp = "^[A-Za-z0-9_.@-]+$", message = "只能包含字母、数字、下划线、点、@ 和连字符") String adminUsername,
        @Size(max = 64) String adminNickname,
        @Size(max = 128) String adminPassword) {
}
