package com.shi.plugin.workflow;

import com.shi.saas.test.ShiArchRules;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * 工作流插件同样受核心架构规则约束。
 *
 * <p>插件最容易犯的两类错误:Controller 直接摸 Entity/Mapper(把接口和持久层焊死,换实现就崩)、
 * 写接口忘了 {@code @AuditLog}(流程审批是要留痕的)。这里把两者挡在 CI 上。
 */
@AnalyzeClasses(packages = "com.shi.plugin.workflow", importOptions = ImportOption.DoNotIncludeTests.class)
class PluginArchitectureTest {

    @ArchTest
    static final ArchRule controllersDoNotUseEntities = ShiArchRules.CONTROLLERS_MUST_NOT_USE_ENTITIES;

    @ArchTest
    static final ArchRule controllersDoNotAccessMappers = ShiArchRules.CONTROLLERS_MUST_NOT_ACCESS_MAPPERS;

    @ArchTest
    static final ArchRule noBeanUtils = ShiArchRules.NO_BEAN_UTILS;

    @ArchTest
    static final ArchRule entitiesExtendBase = ShiArchRules.ENTITIES_MUST_EXTEND_BASE_ENTITY;

    @ArchTest
    static final ArchRule writeEndpointsMustBeAudited = ShiArchRules.WRITE_ENDPOINTS_MUST_BE_AUDITED;
}
