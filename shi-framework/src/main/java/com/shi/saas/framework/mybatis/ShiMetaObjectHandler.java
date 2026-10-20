package com.shi.saas.framework.mybatis;

import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import com.shi.saas.framework.tenant.TenantContext;
import org.apache.ibatis.reflection.MetaObject;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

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
