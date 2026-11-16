package com.shi.saas.test;

import com.baomidou.mybatisplus.annotation.TableName;
import com.shi.saas.framework.audit.AuditLog;
import com.shi.saas.framework.mybatis.AppendOnlyEntity;
import com.shi.saas.framework.mybatis.BaseEntity;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.lang.ArchRule;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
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

    /** 登录/登出所在类:审计规则唯一豁免的对象。 */
    private static final String AUTH_CONTROLLER = "com.shi.saas.module.system.controller.AuthController";

    /** 写接口:四种写映射之一。 */
    private static final DescribedPredicate<JavaMethod> IS_WRITE_ENDPOINT = new DescribedPredicate<>("写接口") {
        @Override
        public boolean test(JavaMethod method) {
            return method.isAnnotatedWith(PostMapping.class)
                    || method.isAnnotatedWith(PutMapping.class)
                    || method.isAnnotatedWith(DeleteMapping.class)
                    || method.isAnnotatedWith(PatchMapping.class);
        }
    };

    /** 审计豁免:只为 login / logout 开口子。用全限定名比较,避免 shi-test 反向依赖 module-system。 */
    private static final DescribedPredicate<JavaMethod> IS_AUDIT_EXEMPT = new DescribedPredicate<>("审计豁免") {
        @Override
        public boolean test(JavaMethod method) {
            String name = method.getName();
            return ("login".equals(name) || "logout".equals(name))
                    && AUTH_CONTROLLER.equals(method.getOwner().getName());
        }
    };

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

    /**
     * 写接口必须留痕:带 {@code @PostMapping} / {@code @PutMapping} / {@code @DeleteMapping} /
     * {@code @PatchMapping} 的 Controller 方法必须同时带 {@code @AuditLog}。
     * <p>豁免只有两个:登录与登出——它们的痕迹在登录日志里,审计表里再记一条没有新信息,
     * 而且登录时还没有"操作者"。
     */
    public static final ArchRule WRITE_ENDPOINTS_MUST_BE_AUDITED = methods()
            .that(IS_WRITE_ENDPOINT)
            .and().areDeclaredInClassesThat().resideInAPackage("..controller..")
            .and(DescribedPredicate.not(IS_AUDIT_EXEMPT))
            .should().beAnnotatedWith(AuditLog.class)
            .because("写接口必须带 @AuditLog,否则变更不可追溯(豁免仅 login/logout)");

    /**
     * 模块边界(架构文档 4.1):模块之外的代码(其他模块、server、扩展项目)只能依赖本模块的
     * {@code api} / {@code spi} 包,不得伸手进 controller / service / mapper / entity / dto / convert / policy。
     * <p>目前只有 system 一个模块,这条规则的实际作用是"锁住未来":新增模块或扩展项目时,
     * 一旦直接调用内部 Service 就会在这里失败,而不是等到升级核心时才炸。
     */
    public static final ArchRule MODULES_MUST_NOT_EXPOSE_INTERNALS = noClasses()
            .that().resideOutsideOfPackage("com.shi.saas.module.system..")
            .and().resideInAPackage("com.shi.saas..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "com.shi.saas.module.system.controller..",
                    "com.shi.saas.module.system.service..",
                    "com.shi.saas.module.system.mapper..",
                    "com.shi.saas.module.system.entity..",
                    "com.shi.saas.module.system.dto..",
                    "com.shi.saas.module.system.convert..",
                    "com.shi.saas.module.system.policy..",
                    "com.shi.saas.module.system.jobs..",
                    "com.shi.saas.module.system.securitycheck..")
            .because("模块之间只能通过 api/spi 包或领域事件交互,内部实现随时可变");
}
