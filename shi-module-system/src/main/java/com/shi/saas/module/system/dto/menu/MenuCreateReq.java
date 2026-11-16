package com.shi.saas.module.system.dto.menu;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 新增菜单/按钮。type:1 目录 2 菜单 3 按钮。目录没有权限标识;菜单、按钮必须有,并且全局唯一;
 * 按钮必须挂在菜单下,菜单挂在目录下或根下,目录挂在根下或目录下。parentId 为 0 表示根。
 * 权限标识、类型、上级在创建后不能修改(修改等于改变所有已授权角色的含义),需要变更请删除后重建。
 */
public record MenuCreateReq(
        @NotNull Long parentId,
        @NotBlank @Size(max = 64) String name,
        @NotNull @Min(1) @Max(3) Integer type,
        @Size(max = 128) @Pattern(regexp = "^[a-z][a-z0-9-]*(:[a-z][a-z0-9-]*){1,3}$", message = "权限标识形如 system:user:list(小写字母、数字、连字符,以冒号分隔 2 到 4 段)") String permission,
        @Size(max = 200) @Pattern(regexp = "^/[A-Za-z0-9/_-]*$", message = "路由路径以 / 开头,只能包含字母、数字、斜杠、下划线和连字符") String path,
        @Size(max = 255) @Pattern(regexp = "^[A-Za-z0-9/_-]+$", message = "组件路径只能包含字母、数字、斜杠、下划线和连字符") String component,
        @Size(max = 100) String icon,
        @Min(0) @Max(9999) Integer sort,
        @Min(0) @Max(1) Integer visible,
        @Min(0) @Max(1) Integer keepAlive) {
}
