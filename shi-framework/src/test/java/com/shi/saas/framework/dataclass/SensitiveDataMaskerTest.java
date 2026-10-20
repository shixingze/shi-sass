package com.shi.saas.framework.dataclass;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SensitiveDataMaskerTest {

    @Test
    void levelsResolveToTheirDefaultMaskAndExplicitChoicesWin() {
        assertThat(SensitiveDataMasker.resolve(Level.PUBLIC, MaskType.FULL)).as("低级别永不脱敏").isEqualTo(MaskType.NONE);
        assertThat(SensitiveDataMasker.resolve(Level.INTERNAL, MaskType.DEFAULT)).isEqualTo(MaskType.NONE);
        assertThat(SensitiveDataMasker.resolve(Level.CONFIDENTIAL, MaskType.DEFAULT)).isEqualTo(MaskType.PARTIAL);
        assertThat(SensitiveDataMasker.resolve(Level.RESTRICTED, MaskType.DEFAULT)).isEqualTo(MaskType.FULL);
        assertThat(SensitiveDataMasker.resolve(Level.RESTRICTED, MaskType.MOBILE)).isEqualTo(MaskType.MOBILE);
        assertThat(SensitiveDataMasker.resolve(Level.RESTRICTED, MaskType.NONE)).as("显式声明不脱敏").isEqualTo(MaskType.NONE);
    }

    @Test
    void partialKeepsAtMostTwoCharactersAtEachEndAndNeverRevealsAShortValue() {
        assertThat(SensitiveDataMasker.mask("John Smith", MaskType.PARTIAL)).isEqualTo("Jo******th");
        assertThat(SensitiveDataMasker.mask("John", MaskType.PARTIAL)).isEqualTo("J***");
        assertThat(SensitiveDataMasker.mask("Li", MaskType.PARTIAL)).isEqualTo("L*");
        assertThat(SensitiveDataMasker.mask("A", MaskType.PARTIAL)).isEqualTo("*");
    }

    @Test
    void formatSpecificMasksFallBackToPartialWhenTheFormatDoesNotMatch() {
        assertThat(SensitiveDataMasker.mask("13812345678", MaskType.MOBILE)).isEqualTo("138****5678");
        assertThat(SensitiveDataMasker.mask("+86 021-1234", MaskType.MOBILE)).isEqualTo("+8********34");
        assertThat(SensitiveDataMasker.mask("john.doe@example.com", MaskType.EMAIL)).isEqualTo("j***@example.com");
        assertThat(SensitiveDataMasker.mask("not-an-email", MaskType.EMAIL)).isEqualTo("no********il");
        assertThat(SensitiveDataMasker.mask("110101199001011234", MaskType.ID_CARD)).isEqualTo("110***********1234");
        assertThat(SensitiveDataMasker.mask("6222021234567890123", MaskType.BANK_CARD)).isEqualTo("622202*********0123");
        assertThat(SensitiveDataMasker.mask("hunter2", MaskType.FULL)).isEqualTo("******");
    }

    @Test
    void masksNeverContainTheOriginalSecret() {
        String secret = "S3cret-Value-123";
        for (MaskType type : MaskType.values()) {
            if (type == MaskType.NONE || type == MaskType.DEFAULT) {
                continue;
            }
            assertThat(SensitiveDataMasker.mask(secret, type)).as(type.name()).isNotEqualTo(secret).doesNotContain("cret-Value");
        }
    }

    @Test
    void nullAndEmptyPassThroughAndNoneDoesNotMask() {
        assertThat(SensitiveDataMasker.mask(null, MaskType.FULL)).isNull();
        assertThat(SensitiveDataMasker.mask("", MaskType.FULL)).isEmpty();
        assertThat(SensitiveDataMasker.mask("plain", MaskType.NONE)).isEqualTo("plain");
    }

    @Test
    void sensitiveNamesCoverTheAgreedKeywords() {
        for (String name : new String[]{"password", "newPassword", "secretKey", "accessToken", "apiKey", "api_key",
                "idCardNo", "id_card", "mobile", "phone", "email", "credential"}) {
            assertThat(SensitiveNames.matches(name)).as(name).isTrue();
        }
        for (String name : new String[]{"username", "nickname", "deptId", "remark", "status"}) {
            assertThat(SensitiveNames.matches(name)).as(name).isFalse();
        }
    }
}
