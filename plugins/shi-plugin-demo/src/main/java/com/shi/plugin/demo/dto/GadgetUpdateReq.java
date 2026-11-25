package com.shi.plugin.demo.dto;

import jakarta.validation.constraints.Size;

/** 修改示例业务:null 字段表示不修改(与核心模块的 patch 语义一致)。 */
public record GadgetUpdateReq(
        @Size(max = 64) String name,
        @Size(max = 128) String spec,
        Integer status,
        @Size(max = 255) String remark) {
}
