package com.shi.saas.module.system.dto.role;

import java.util.List;

/** 角色详情:基本信息 + 已授权的菜单 + 自定义数据范围的部门。 */
public record RoleDetailResp(RoleResp role, List<Long> menuIds, List<Long> deptIds) {
}
