package com.shi.saas.module.system.dto.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ConfigCreateReq(
        @NotBlank @Size(max = 128) @Pattern(regexp = "^[A-Za-z][A-Za-z0-9_.:-]*$", message = "以字母开头,只能包含字母、数字和 _ . : -") String configKey,
        @NotNull @Size(max = 2048) String configValue,
        @NotBlank @Size(max = 100) String name,
        @Min(0) @Max(1) Integer sensitive,
        @Size(max = 255) String remark) {
}
