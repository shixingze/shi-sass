package com.shi.saas.server;

import com.shi.saas.test.SensitiveFieldArchRule;
import com.shi.saas.test.ShiArchRules;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/** 对整个发行版(含所有模块)应用通用架构规则。 */
@AnalyzeClasses(packages = "com.shi.saas", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule controllersDoNotUseEntities = ShiArchRules.CONTROLLERS_MUST_NOT_USE_ENTITIES;

    @ArchTest
    static final ArchRule controllersDoNotAccessMappers = ShiArchRules.CONTROLLERS_MUST_NOT_ACCESS_MAPPERS;

    @ArchTest
    static final ArchRule noBeanUtils = ShiArchRules.NO_BEAN_UTILS;

    @ArchTest
    static final ArchRule entitiesExtendBase = ShiArchRules.ENTITIES_MUST_EXTEND_BASE_ENTITY;

    @ArchTest
    static final ArchRule sensitiveFieldsAreClassified = SensitiveFieldArchRule.SENSITIVE_STRING_FIELDS_MUST_BE_CLASSIFIED;

    @ArchTest
    static final ArchRule highLevelsAreStrings = SensitiveFieldArchRule.HIGH_LEVELS_REQUIRE_STRING;

    @ArchTest
    static final ArchRule writeEndpointsMustBeAudited = ShiArchRules.WRITE_ENDPOINTS_MUST_BE_AUDITED;

    @ArchTest
    static final ArchRule modulesMustNotExposeInternals = ShiArchRules.MODULES_MUST_NOT_EXPOSE_INTERNALS;
}
