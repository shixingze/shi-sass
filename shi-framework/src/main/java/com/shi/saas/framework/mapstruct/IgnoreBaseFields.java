package com.shi.saas.framework.mapstruct;

import org.mapstruct.Mapping;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

/**
 * 入站映射(Req → 全局表实体)时忽略内部字段的组合注解,防止批量赋值。
 * 租户表实体请使用 {@link IgnoreTenantBaseFields}。
 */
@Retention(RetentionPolicy.CLASS)
@Mapping(target = "id", ignore = true)
@Mapping(target = "createdBy", ignore = true)
@Mapping(target = "createdAt", ignore = true)
@Mapping(target = "updatedBy", ignore = true)
@Mapping(target = "updatedAt", ignore = true)
@Mapping(target = "deleted", ignore = true)
@Mapping(target = "version", ignore = true)
public @interface IgnoreBaseFields {
}
