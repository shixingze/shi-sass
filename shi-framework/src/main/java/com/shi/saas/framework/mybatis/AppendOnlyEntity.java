package com.shi.saas.framework.mybatis;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 只追加的日志类租户表(审计日志、登录日志)的基类:只有 id、tenant_id、created_at,
 * 没有逻辑删除与乐观锁——这些表通过数据库触发器禁止 UPDATE/DELETE(文档 02)。
 */
@Getter
@Setter
public abstract class AppendOnlyEntity implements Serializable {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    @TableField(updateStrategy = FieldStrategy.NEVER)
    private Long tenantId;

    /** UTC。 */
    @TableField(fill = FieldFill.INSERT, updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime createdAt;
}
