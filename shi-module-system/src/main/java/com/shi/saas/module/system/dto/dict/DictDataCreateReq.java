package com.shi.saas.module.system.dto.dict;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DictDataCreateReq(
        @NotBlank @Size(max = 100) String dictType,
        @NotBlank @Size(max = 100) String label,
        @NotBlank @Size(max = 100) String value,
        Integer sort,
        @Size(max = 32) String color,
        @Size(max = 255) String remark) {
}
