package com.shi.saas.framework.mapstruct;

import org.mapstruct.Mapping;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

/** 入站映射(Req → 租户表实体)时忽略内部字段,包含 tenantId。 */
@Retention(RetentionPolicy.CLASS)
@Mapping(target = "id", ignore = true)
@Mapping(target = "tenantId", ignore = true)
@Mapping(target = "createdBy", ignore = true)
@Mapping(target = "createdAt", ignore = true)
@Mapping(target = "updatedBy", ignore = true)
@Mapping(target = "updatedAt", ignore = true)
@Mapping(target = "deleted", ignore = true)
@Mapping(target = "version", ignore = true)
public @interface IgnoreTenantBaseFields {
}
