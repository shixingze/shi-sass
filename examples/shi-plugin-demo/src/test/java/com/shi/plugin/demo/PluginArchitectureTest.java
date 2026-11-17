package com.shi.plugin.demo;

import com.shi.saas.test.ShiArchRules;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * 插件同样受核心的架构规则约束。
 *
 * <p>这些规则由 {@code shi-test} 提供,在任何项目里都能这样引用——插件不是"规则之外的地带":
 * 一旦 Controller 直接摸 Entity、写接口漏了 {@code @AuditLog},CI 就会失败。
 */
@AnalyzeClasses(packages = "com.shi.plugin.demo", importOptions = ImportOption.DoNotIncludeTests.class)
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
