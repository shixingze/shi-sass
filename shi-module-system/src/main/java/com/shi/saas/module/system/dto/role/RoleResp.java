package com.shi.saas.module.system.dto.role;

import java.time.LocalDateTime;

public record RoleResp(
        Long id,
        String code,
        String name,
        Integer type,
        Integer dataScope,
        Integer sort,
        Integer status,
        String remark,
        LocalDateTime createdAt) {
}
