package com.shi.saas.test;

import com.baomidou.mybatisplus.annotation.TableName;
import com.shi.saas.framework.mybatis.AppendOnlyEntity;
import com.shi.saas.framework.mybatis.BaseEntity;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * 通用架构规则(架构文档第 17 节)。使用者在自己的项目里这样引用:
 * <pre>{@code
 * @AnalyzeClasses(packages = "com.mycompany")
 * class ArchTests {
 *     @ArchTest static final ArchRule r1 = ShiArchRules.CONTROLLERS_MUST_NOT_USE_ENTITIES;
 * }
 * }</pre>
 */
public final class ShiArchRules {

    private ShiArchRules() {
    }

    /** Controller 不得依赖 Entity:入参/出参只用 Req/Resp,防止批量赋值与内部字段泄漏。 */
    public static final ArchRule CONTROLLERS_MUST_NOT_USE_ENTITIES = noClasses()
            .that().resideInAPackage("..controller..")
            .should().dependOnClassesThat().resideInAPackage("..entity..")
            .because("Controller 只能使用 Req/Resp,不得接收或返回 Entity");

    /** 禁用 BeanUtils:对象转换统一使用 MapStruct(编译期检查,无反射)。 */
    public static final ArchRule NO_BEAN_UTILS = noClasses()
            .should().dependOnClassesThat().haveFullyQualifiedName("org.springframework.beans.BeanUtils")
            .because("对象转换统一使用 MapStruct");

    /**
     * 所有映射到表的实体必须继承 BaseEntity / TenantBaseEntity(公共字段、逻辑删除、乐观锁),
     * 或只追加的日志实体基类 AppendOnlyEntity。关系表不建实体,用带注解的 Mapper 访问。
     */
    public static final ArchRule ENTITIES_MUST_EXTEND_BASE_ENTITY = classes()
            .that().areAnnotatedWith(TableName.class)
            .should().beAssignableTo(BaseEntity.class)
            .orShould().beAssignableTo(AppendOnlyEntity.class)
            .because("实体必须继承 BaseEntity、TenantBaseEntity 或 AppendOnlyEntity");

    /** Controller 不得直接访问 Mapper,必须经过 Service。 */
    public static final ArchRule CONTROLLERS_MUST_NOT_ACCESS_MAPPERS = noClasses()
            .that().resideInAPackage("..controller..")
            .should().dependOnClassesThat().resideInAPackage("..mapper..")
            .because("Controller 必须经过 Service,以保证事务与数据权限");
}
