package com.shi.plugin.demo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 新增示例业务。 */
public record GadgetCreateReq(
        @NotBlank @Size(max = 64) String name,
        @Size(max = 128) String spec,
        @Size(max = 255) String remark) {
}
