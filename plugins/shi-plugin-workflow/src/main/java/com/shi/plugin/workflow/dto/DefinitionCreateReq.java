package com.shi.plugin.workflow.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 新建流程定义。 */
public record DefinitionCreateReq(
        @NotBlank @Pattern(regexp = "^[a-zA-Z][a-zA-Z0-9_-]{1,63}$",
                message = "流程 key 只能包含字母、数字、下划线与短横线,且以字母开头") String key,
        @NotBlank @Size(max = 128) String name,
        @Size(max = 64) String category,
        @Size(max = 255) String remark,
        String flowJson) {
}
