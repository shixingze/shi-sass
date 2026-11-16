package com.shi.saas.module.system.dto.role;

/** 角色摘要(用户列表里展示、角色下拉选项)。 */
public record RoleBrief(Long id, String code, String name, Integer status) {
}
