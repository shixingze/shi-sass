package com.shi.saas.test;

import com.baomidou.mybatisplus.annotation.TableName;
import com.shi.saas.framework.dataclass.DataClass;
import com.shi.saas.framework.dataclass.Level;
import com.shi.saas.framework.dataclass.MaskType;
import com.shi.saas.framework.dataclass.SensitiveDataMasker;
import com.shi.saas.framework.dataclass.SensitiveNames;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaField;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.fields;

/**
 * 数据分级覆盖率规则(架构文档第 9.2 节)。使用者在自己的项目里同样引用:
 * <pre>{@code
 * @ArchTest static final ArchRule r1 = SensitiveFieldArchRule.SENSITIVE_STRING_FIELDS_MUST_BE_CLASSIFIED;
 * @ArchTest static final ArchRule r2 = SensitiveFieldArchRule.HIGH_LEVELS_REQUIRE_STRING;
 * }</pre>
 * 范围:实体({@code @TableName})和响应 DTO(类名以 {@code Resp} 结尾)。请求 DTO 天然会带密码等输入,不在范围内。
 */
public final class SensitiveFieldArchRule {

    private SensitiveFieldArchRule() {
    }

    private static final DescribedPredicate<JavaClass> ENTITY_OR_RESPONSE =
            new DescribedPredicate<>("entities (@TableName) or response DTOs (*Resp)") {
                @Override
                public boolean test(JavaClass type) {
                    return type.isAnnotatedWith(TableName.class) || type.getSimpleName().endsWith("Resp");
                }
            };

    /**
     * 名称含 password / mobile / email 等的 String 字段必须声明 {@link DataClass}(哪怕是 PUBLIC,也要有人明确决定)。
     * 漏标意味着该字段会在响应里明文输出,审计里也只能靠名称兜底。
     */
    public static final ArchRule SENSITIVE_STRING_FIELDS_MUST_BE_CLASSIFIED = fields()
            .that().areDeclaredInClassesThat(ENTITY_OR_RESPONSE)
            .and().haveRawType(String.class)
            .and(new DescribedPredicate<JavaField>("have a sensitive name") {
                @Override
                public boolean test(JavaField field) {
                    return SensitiveNames.matches(field.getName()) && !field.getModifiers().contains(
                            com.tngtech.archunit.core.domain.JavaModifier.STATIC);
                }
            })
            .should().beAnnotatedWith(DataClass.class)
            .because("敏感字段必须声明 @DataClass,否则会在响应里明文输出");

    /** CONFIDENTIAL / RESTRICTED(且未显式声明不脱敏)的字段必须是 String:脱敏后类型会变,其他类型无法脱敏。 */
    public static final ArchRule HIGH_LEVELS_REQUIRE_STRING = fields()
            .that().areAnnotatedWith(DataClass.class)
            .should(new ArchCondition<JavaField>("be String when masked (CONFIDENTIAL/RESTRICTED without mask = NONE)") {
                @Override
                public void check(JavaField field, ConditionEvents events) {
                    DataClass meta = field.getAnnotationOfType(DataClass.class);
                    Level level = meta.value();
                    MaskType mask = SensitiveDataMasker.resolve(level, meta.mask());
                    if (mask != MaskType.NONE && !field.getRawType().isEquivalentTo(String.class)) {
                        events.add(SimpleConditionEvent.violated(field, field.getFullName() + " 标注了 " + level
                                + ",但类型是 " + field.getRawType().getSimpleName() + ":只有 String 字段可以脱敏"));
                    }
                }
            });
}
