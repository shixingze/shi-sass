package com.shi.plugin.demo.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.shi.saas.framework.dataclass.DataClass;
import com.shi.saas.framework.dataclass.Level;
import com.shi.saas.framework.mybatis.TenantBaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 插件的业务表实体。
 *
 * <p>继承 {@link TenantBaseEntity} 即自动获得:租户隔离({@code tenant_id} 由框架强制写入,查询自动追加条件)、
 * 逻辑删除、乐观锁、审计字段。插件<b>不需要</b>自己处理这些,也不应该自己拼 {@code tenant_id}。
 */
@Getter
@Setter
@TableName("plugin_demo_gadget")
public class DemoGadget extends TenantBaseEntity {

    /** 名称。同一租户内不重复(见迁移里的唯一索引)。 */
    @DataClass(value = Level.INTERNAL, label = "示例名称")
    private String name;

    /** 规格说明。 */
    @DataClass(value = Level.INTERNAL, label = "规格")
    private String spec;

    /** 0=启用 1=停用。 */
    @DataClass(value = Level.INTERNAL, label = "状态")
    private Integer status;

    @DataClass(value = Level.INTERNAL, label = "备注")
    private String remark;
}
