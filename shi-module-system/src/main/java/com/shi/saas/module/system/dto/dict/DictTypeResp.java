package com.shi.saas.module.system.dto.dict;

import java.time.LocalDateTime;

public record DictTypeResp(Long id, String type, String name, Integer status, String remark, LocalDateTime createdAt) {
}
