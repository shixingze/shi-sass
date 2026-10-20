package com.shi.saas.module.system.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.shi.saas.framework.mybatis.TenantBaseEntity;
import com.shi.saas.framework.dataclass.DataClass;
import com.shi.saas.framework.dataclass.Level;
import lombok.Getter;
import lombok.Setter;

/** 租户级参数配置。sensitive=1 的值在接口返回时脱敏。 */
@Getter
@Setter
@TableName("sys_config")
public class SysConfig extends TenantBaseEntity {

    @DataClass(value = Level.PUBLIC, label = "参数键")
    private String configKey;
    @DataClass(value = Level.INTERNAL, label = "参数值")
    private String configValue;
    @DataClass(value = Level.PUBLIC, label = "参数名称")
    private String name;
    /** sensitive 是 MySQL 保留字,映射时加反引号。 */
    @TableField("`sensitive`")
    @DataClass(value = Level.INTERNAL, label = "敏感")
    private Integer sensitive;
    @DataClass(value = Level.INTERNAL, label = "备注")
    private String remark;
}
