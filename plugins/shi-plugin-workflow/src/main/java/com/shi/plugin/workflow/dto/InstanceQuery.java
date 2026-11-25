package com.shi.plugin.workflow.dto;

/** 实例列表查询。 */
public record InstanceQuery(String keyword, String status, String defKey, Integer page, Integer size) {
}
