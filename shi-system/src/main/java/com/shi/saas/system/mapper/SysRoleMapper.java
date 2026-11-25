package com.shi.saas.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shi.saas.system.entity.SysRole;

/** 角色表本身没有部门维度,不做数据范围过滤;租户隔离由拦截器负责。 */
public interface SysRoleMapper extends BaseMapper<SysRole> {
}
