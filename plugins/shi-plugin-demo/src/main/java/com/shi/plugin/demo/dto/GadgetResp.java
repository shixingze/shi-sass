package com.shi.plugin.demo.dto;

import java.time.LocalDateTime;

/** 示例业务响应。Long 型 id 由前端按字符串处理。 */
public record GadgetResp(
        Long id,
        String name,
        String spec,
        Integer status,
        String remark,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
