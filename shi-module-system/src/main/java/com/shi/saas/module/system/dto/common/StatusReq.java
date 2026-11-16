package com.shi.saas.module.system.dto.common;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** 启用/停用。0 启用,1 停用。 */
public record StatusReq(@NotNull @Min(0) @Max(1) Integer status) {
}
