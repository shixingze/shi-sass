package com.shi.saas.module.system.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.shi.saas.framework.mybatis.BaseEntity;
import com.shi.saas.framework.dataclass.DataClass;
import com.shi.saas.framework.dataclass.Level;
import lombok.Getter;
import lombok.Setter;

/** 字典数据(全局表,只有平台租户可以修改)。 */
@Getter
@Setter
@TableName("sys_dict_data")
public class SysDictData extends BaseEntity {

    @DataClass(value = Level.PUBLIC, label = "字典类型")
    private String dictType;
    @DataClass(value = Level.PUBLIC, label = "标签")
    private String label;
    /** value 是 MySQL 关键字,映射时加反引号。 */
    @TableField("`value`")
    @DataClass(value = Level.PUBLIC, label = "值")
    private String value;
    @DataClass(value = Level.INTERNAL, label = "排序")
    private Integer sort;
    @DataClass(value = Level.INTERNAL, label = "颜色")
    private String color;
    @DataClass(value = Level.INTERNAL, label = "状态")
    private Integer status;
    @DataClass(value = Level.INTERNAL, label = "备注")
    private String remark;
}
