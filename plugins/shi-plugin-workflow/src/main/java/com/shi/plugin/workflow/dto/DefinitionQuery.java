package com.shi.plugin.workflow.dto;

/** 流程定义列表查询。 */
public record DefinitionQuery(String keyword, Integer status, Integer page, Integer size) {
}
