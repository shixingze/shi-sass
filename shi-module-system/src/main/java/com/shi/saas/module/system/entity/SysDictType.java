package com.shi.saas.module.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.shi.saas.framework.mybatis.BaseEntity;
import com.shi.saas.framework.dataclass.DataClass;
import com.shi.saas.framework.dataclass.Level;
import lombok.Getter;
import lombok.Setter;

/** 字典类型(全局表,只有平台租户可以修改)。 */
@Getter
@Setter
@TableName("sys_dict_type")
public class SysDictType extends BaseEntity {

    @DataClass(value = Level.PUBLIC, label = "字典类型")
    private String type;
    @DataClass(value = Level.PUBLIC, label = "字典名称")
    private String name;
    @DataClass(value = Level.INTERNAL, label = "状态")
    private Integer status;
    @DataClass(value = Level.INTERNAL, label = "备注")
    private String remark;
}
