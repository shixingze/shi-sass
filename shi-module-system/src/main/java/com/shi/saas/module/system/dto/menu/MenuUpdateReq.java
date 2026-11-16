package com.shi.saas.module.system.dto.menu;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 修改菜单展示信息与状态,null 表示不修改。权限标识、类型、上级不可修改。
 * 停用菜单(status=1)会让所有已拥有它的在线用户立即失去对应权限。
 */
public record MenuUpdateReq(
        @Size(max = 64) String name,
        @Size(max = 200) @Pattern(regexp = "^/[A-Za-z0-9/_-]*$", message = "路由路径以 / 开头,只能包含字母、数字、斜杠、下划线和连字符") String path,
        @Size(max = 255) @Pattern(regexp = "^[A-Za-z0-9/_-]+$", message = "组件路径只能包含字母、数字、斜杠、下划线和连字符") String component,
        @Size(max = 100) String icon,
        @Min(0) @Max(9999) Integer sort,
        @Min(0) @Max(1) Integer visible,
        @Min(0) @Max(1) Integer keepAlive,
        @Min(0) @Max(1) Integer status) {
}
