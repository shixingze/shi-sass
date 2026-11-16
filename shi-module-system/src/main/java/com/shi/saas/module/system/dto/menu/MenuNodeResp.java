package com.shi.saas.module.system.dto.menu;

/** 可授权的菜单/权限点(平铺,前端按 parentId 组树)。 */
public record MenuNodeResp(Long id, Long parentId, String name, Integer type, String permission, Integer sort) {
}
