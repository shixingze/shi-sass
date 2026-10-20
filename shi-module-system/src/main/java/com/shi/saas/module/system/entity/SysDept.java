package com.shi.saas.module.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.shi.saas.framework.mybatis.TenantBaseEntity;
import com.shi.saas.framework.dataclass.DataClass;
import com.shi.saas.framework.dataclass.Level;
import lombok.Getter;
import lombok.Setter;

/** 部门(租户表)。ancestors 为祖先路径,形如 ",100,101,"。 */
@Getter
@Setter
@TableName("sys_dept")
public class SysDept extends TenantBaseEntity {

    @DataClass(value = Level.INTERNAL, label = "上级部门")
    private Long parentId;
    @DataClass(value = Level.INTERNAL, label = "祖级路径")
    private String ancestors;
    @DataClass(value = Level.PUBLIC, label = "部门名称")
    private String name;
    @DataClass(value = Level.INTERNAL, label = "排序")
    private Integer sort;
    @DataClass(value = Level.INTERNAL, label = "负责人")
    private Long leaderId;
    @DataClass(value = Level.INTERNAL, label = "状态")
    private Integer status;
}
