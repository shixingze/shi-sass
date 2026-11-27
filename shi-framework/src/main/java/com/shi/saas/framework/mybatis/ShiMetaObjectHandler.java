package com.shi.saas.framework.mybatis;

import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import com.shi.saas.framework.tenant.TenantContext;
import org.apache.ibatis.reflection.MetaObject;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

/**
 * 公共字段的自动填充:插入写全量,更新只写"操作人 + 时间"。
 *
 * <p>插入时填充 createdAt / updatedAt / deleted / version;有登录主体时再填 createdBy / updatedBy。
 * 时间一律取 UTC,与库里的 {@code connectionTimeZone=UTC} 对齐。
 *
 * <p>两条容易踩的规则:
 * <ul>
 *   <li><b>租户表强制写入当前租户</b>——只要实体有 tenantId 字段,就用 {@code TenantContext.require()}
 *       覆盖任何外部传入值,杜绝"前端传 tenantId 越权写别人数据";</li>
 *   <li><b>更新时显式写 updatedAt</b>——不能依赖列上的 {@code ON UPDATE CURRENT_TIMESTAMP}:
 *       实体里带着旧值提交时该机制不触发。</li>
 * </ul>
 *
 * <p>操作者由 {@link OperatorProvider} 提供:框架默认返回空,由上层(鉴权侧)注册实际实现。
 */
public class ShiMetaObjectHandler implements MetaObjectHandler {

    private final OperatorProvider operatorProvider;

    public ShiMetaObjectHandler(OperatorProvider operatorProvider) {
        this.operatorProvider = operatorProvider;
    }

    @Override
    public void insertFill(MetaObject metaObject) {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        strictInsertFill(metaObject, "createdAt", LocalDateTime.class, now);
        strictInsertFill(metaObject, "updatedAt", LocalDateTime.class, now);
        strictInsertFill(metaObject, "deleted", Long.class, 0L);
        strictInsertFill(metaObject, "version", Integer.class, 0);

        Long operator = operatorProvider.currentUserId().orElse(null);
        if (operator != null) {
            strictInsertFill(metaObject, "createdBy", Long.class, operator);
            strictInsertFill(metaObject, "updatedBy", Long.class, operator);
        }

        // 租户表:强制写入当前租户,覆盖任何外部传入值
        if (metaObject.hasSetter("tenantId")) {
            setFieldValByName("tenantId", TenantContext.require(), metaObject);
        }
    }

    @Override
    public void updateFill(MetaObject metaObject) {
        // 显式写入,避免实体里残留旧值导致 ON UPDATE CURRENT_TIMESTAMP 不触发
        setFieldValByName("updatedAt", LocalDateTime.now(ZoneOffset.UTC), metaObject);
        operatorProvider.currentUserId()
                .ifPresent(id -> setFieldValByName("updatedBy", id, metaObject));
    }
}
