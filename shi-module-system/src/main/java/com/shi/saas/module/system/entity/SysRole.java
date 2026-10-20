package com.shi.saas.module.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.shi.saas.framework.mybatis.TenantBaseEntity;
import com.shi.saas.framework.dataclass.DataClass;
import com.shi.saas.framework.dataclass.Level;
import lombok.Getter;
import lombok.Setter;

/** 角色(租户表)。type:1 内置(不可删除、授权不可改),2 自定义。 */
@Getter
@Setter
@TableName("sys_role")
public class SysRole extends TenantBaseEntity {

    public static final int TYPE_BUILTIN = 1;
    public static final int TYPE_CUSTOM = 2;

    @DataClass(value = Level.PUBLIC, label = "角色编码")
    private String code;
    @DataClass(value = Level.PUBLIC, label = "角色名称")
    private String name;
    @DataClass(value = Level.INTERNAL, label = "类型")
    private Integer type;
    /** 1 全部 2 本部门及以下 3 仅本部门 4 仅本人 5 自定义。 */
    @DataClass(value = Level.INTERNAL, label = "数据范围")
    private Integer dataScope;
    @DataClass(value = Level.INTERNAL, label = "排序")
    private Integer sort;
    /** 0 启用,1 停用。 */
    @DataClass(value = Level.INTERNAL, label = "状态")
    private Integer status;
    @DataClass(value = Level.INTERNAL, label = "备注")
    private String remark;
}
