package com.shi.saas.module.system.dto.tenant;

import java.time.LocalDateTime;

/** builtin:平台内置套餐(包含全部菜单,自动维护,不可删除);tenantCount:正在使用它的租户数。 */
public record PackageResp(
        Long id,
        String name,
        Integer status,
        String remark,
        boolean builtin,
        long tenantCount,
        LocalDateTime createdAt) {
}
