package com.shi.saas.module.system.dto.tenant;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 修改套餐,null 表示不修改。menuIds 给出时整体替换套餐的菜单,并立即同步到所有使用该套餐的租户
 * (内置租户管理员角色等于套餐全部菜单,其他角色超出套餐的菜单被收回)。
 */
public record PackageUpdateReq(
        @Size(max = 64) String name,
        @Min(0) @Max(1) Integer status,
        @Size(max = 255) String remark,
        @Size(max = 2000) List<Long> menuIds) {
}
