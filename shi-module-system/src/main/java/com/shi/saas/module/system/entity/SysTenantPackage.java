package com.shi.saas.module.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.shi.saas.framework.dataclass.DataClass;
import com.shi.saas.framework.dataclass.Level;
import com.shi.saas.framework.mybatis.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/** 租户套餐(全局表,不隔离租户)。套餐包含的菜单是租户所能获得权限的上限,关系保存在 sys_package_menu。 */
@Getter
@Setter
@TableName("sys_tenant_package")
public class SysTenantPackage extends BaseEntity {

    @DataClass(value = Level.PUBLIC, label = "套餐名称")
    private String name;
    /** 0 启用,1 停用。停用的套餐不能再分配给租户,已使用它的租户不受影响。 */
    @DataClass(value = Level.INTERNAL, label = "状态")
    private Integer status;
    @DataClass(value = Level.INTERNAL, label = "备注")
    private String remark;
}
