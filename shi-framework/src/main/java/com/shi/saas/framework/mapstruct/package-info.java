/**
 * MapStruct 的公共配置与映射注解。
 *
 * <p>{@code ShiMapperConfig} 统一了全项目的映射策略:组件模型用 spring、<b>目标字段漏映射直接编译失败</b>
 * (unmappedTargetPolicy = ERROR)、更新映射时源字段为 null 不覆盖目标(nullValuePropertyMappingStrategy = IGNORE)。
 *
 * <p>{@code @IgnoreTenantBaseFields} 用于入站映射(Req → 租户表实体),忽略 id、tenantId 与审计字段,
 * 防止前端传来的值覆盖框架维护的列;全局表实体用 {@code ShiMapperConfig} 的默认规则即可。
 *
 * <p>依赖方向:本包<b>不依赖</b>其他 framework 包;被 system 与各业务插件的 convert 层使用。
 */
package com.shi.saas.framework.mapstruct;
