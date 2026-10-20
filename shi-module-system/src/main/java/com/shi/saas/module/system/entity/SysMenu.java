package com.shi.saas.module.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.shi.saas.framework.mybatis.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/** 菜单与权限点(全局表,不隔离租户)。type:1 目录 2 菜单 3 按钮。 */
@Getter
@Setter
@TableName("sys_menu")
public class SysMenu extends BaseEntity {

    private Long parentId;
    private String name;
    private Integer type;
    private String permission;
    private String path;
    private String component;
    private String icon;
    private Integer sort;
    private Integer visible;
    private Integer keepAlive;
    private Integer status;
}
