package com.shi.saas.module.system.dto.dict;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record DictTypeCreateReq(
        @NotBlank @Size(max = 100) @Pattern(regexp = "^[a-z][a-z0-9_]*$", message = "以小写字母开头,只能包含小写字母、数字和下划线") String type,
        @NotBlank @Size(max = 100) String name,
        @Size(max = 255) String remark) {
}
