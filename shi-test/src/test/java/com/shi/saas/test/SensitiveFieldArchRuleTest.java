package com.shi.saas.test;

import com.baomidou.mybatisplus.annotation.TableName;
import com.shi.saas.framework.dataclass.DataClass;
import com.shi.saas.framework.dataclass.Level;
import com.shi.saas.framework.dataclass.MaskType;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 覆盖率规则本身的测试:确认它能抓住漏标,也不会误伤。 */
class SensitiveFieldArchRuleTest {

    @TableName("t_leaky")
    static class LeakyEntity {
        String username;
        String password;
        @DataClass(Level.CONFIDENTIAL) String email;
    }

    @TableName("t_ok")
    static class CleanEntity {
        String username;
        @DataClass(Level.RESTRICTED) String password;
        @DataClass(value = Level.PUBLIC, label = "邮箱") String email;
        Integer mustChangePassword;          // 非 String:不在"命名兜底"范围
        static final String TOKEN_PREFIX = "x";   // static 常量不算字段数据
    }

    record LeakyResp(Long id, String mobile) {
    }

    record CleanResp(Long id, @DataClass(value = Level.RESTRICTED, mask = MaskType.MOBILE) String mobile, boolean mustChangePassword) {
    }

    record CreateReq(String username, String password) {
    }

    static class NotAnEntity {
        String password;
    }

    record BrokenResp(@DataClass(Level.RESTRICTED) Integer pin) {
    }

    record ExplicitNoMaskResp(@DataClass(value = Level.RESTRICTED, mask = MaskType.NONE) Integer pin) {
    }

    private static JavaClasses classes(Class<?>... types) {
        return new ClassFileImporter().importClasses(types);
    }

    @Test
    void unclassifiedSensitiveFieldsInEntitiesAndResponsesAreReported() {
        assertThatThrownBy(() -> SensitiveFieldArchRule.SENSITIVE_STRING_FIELDS_MUST_BE_CLASSIFIED.check(classes(LeakyEntity.class)))
                .hasMessageContaining("password").hasMessageNotContaining("username").hasMessageNotContaining("email");
        assertThatThrownBy(() -> SensitiveFieldArchRule.SENSITIVE_STRING_FIELDS_MUST_BE_CLASSIFIED.check(classes(LeakyResp.class)))
                .hasMessageContaining("mobile");
    }

    @Test
    void classifiedFieldsRequestDtosAndOtherClassesAreLeftAlone() {
        assertThatCode(() -> SensitiveFieldArchRule.SENSITIVE_STRING_FIELDS_MUST_BE_CLASSIFIED.check(
                classes(CleanEntity.class, CleanResp.class, CreateReq.class, NotAnEntity.class))).doesNotThrowAnyException();
    }

    @Test
    void maskedLevelsOnNonStringFieldsAreReportedUnlessMaskingIsExplicitlyOff() {
        assertThatThrownBy(() -> SensitiveFieldArchRule.HIGH_LEVELS_REQUIRE_STRING.check(classes(BrokenResp.class)))
                .hasMessageContaining("pin").hasMessageContaining("只有 String 字段可以脱敏");
        assertThatCode(() -> SensitiveFieldArchRule.HIGH_LEVELS_REQUIRE_STRING.check(classes(ExplicitNoMaskResp.class, CleanResp.class)))
                .doesNotThrowAnyException();
    }
}
