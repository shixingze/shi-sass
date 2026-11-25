package com.shi.plugin.workflow.dto;

import jakarta.validation.constraints.Size;

/** 保存草稿(设计器每次保存都走它)。 */
public record DefinitionSaveReq(
        @Size(max = 128) String name,
        @Size(max = 64) String category,
        @Size(max = 255) String remark,
        String flowJson) {
}
