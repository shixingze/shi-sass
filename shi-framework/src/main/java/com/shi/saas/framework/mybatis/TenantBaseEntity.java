package com.shi.saas.framework.mybatis;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import lombok.Getter;
import lombok.Setter;

/**
 * 租户业务表基类。
 * <p>tenantId 由 {@link ShiMetaObjectHandler} 在插入时强制写入当前租户(覆盖任何传入值),
 * 且永不出现在 UPDATE 的 SET 中,防止通过更新把数据"搬"到别的租户。
 */
@Getter
@Setter
public abstract class TenantBaseEntity extends BaseEntity {

    @TableField(updateStrategy = FieldStrategy.NEVER)
    private Long tenantId;
}
