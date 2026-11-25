package com.shi.plugin.workflow.dto;

/** 请假单查询。 */
public record LeaveQuery(String keyword, Integer status, Integer page, Integer size) {
}
