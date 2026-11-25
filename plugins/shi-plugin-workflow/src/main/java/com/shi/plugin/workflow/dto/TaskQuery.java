package com.shi.plugin.workflow.dto;

/** 任务查询:scope=todo 待办,scope=done 已办。 */
public record TaskQuery(String scope, String keyword, Integer page, Integer size) {
}
