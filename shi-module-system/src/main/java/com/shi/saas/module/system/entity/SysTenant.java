package com.shi.saas.module.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.shi.saas.framework.mybatis.BaseEntity;
import com.shi.saas.framework.dataclass.DataClass;
import com.shi.saas.framework.dataclass.Level;
import com.shi.saas.framework.dataclass.MaskType;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 租户(全局表,不隔离租户)。 */
@Getter
@Setter
@TableName("sys_tenant")
public class SysTenant extends BaseEntity {

    @DataClass(value = Level.PUBLIC, label = "租户编码")
    private String code;
    @DataClass(value = Level.PUBLIC, label = "租户名称")
    private String name;
    @DataClass(value = Level.INTERNAL, label = "套餐")
    private Long packageId;
    @DataClass(value = Level.CONFIDENTIAL, label = "联系人")
    private String contactName;
    @DataClass(value = Level.RESTRICTED, mask = MaskType.MOBILE, label = "联系电话")
    private String contactPhone;
    @DataClass(value = Level.INTERNAL, label = "绑定域名")
    private String domain;
    @DataClass(value = Level.INTERNAL, label = "账号上限")
    private Integer maxUsers;
    @DataClass(value = Level.INTERNAL, label = "到期时间")
    private LocalDateTime expireAt;
    @DataClass(value = Level.INTERNAL, label = "状态")
    private Integer status;
    @DataClass(value = Level.INTERNAL, label = "备注")
    private String remark;
}
