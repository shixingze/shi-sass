package com.shi.saas.system.dto.dept;

import java.time.LocalDateTime;

public record DeptResp(
        Long id,
        Long parentId,
        String name,
        Integer sort,
        Long leaderId,
        Integer status,
        LocalDateTime createdAt) {
}
