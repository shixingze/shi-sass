package com.shi.saas.framework.dataclass;

import org.apache.ibatis.type.JdbcType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Base64;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EncryptedTypeHandlerTest {

    private final EncryptedTypeHandler handler = new EncryptedTypeHandler();

    @AfterEach
    void reset() {
        DataCipherHolder.set(null);
    }

    private static void configure() {
        DataClassProperties p = new DataClassProperties();
        p.setKeys(new java.util.LinkedHashMap<>(Map.of("v1", Base64.getEncoder().encodeToString(new byte[32]))));
        DataCipherHolder.set(DataCipher.from(p));
    }

    @Test
    void writesCiphertextAndReadsPlaintextBack() throws Exception {
        configure();
        PreparedStatement ps = mock(PreparedStatement.class);

        handler.setParameter(ps, 1, "110101199001011234", JdbcType.VARCHAR);

        ArgumentCaptor<String> stored = ArgumentCaptor.forClass(String.class);
        verify(ps).setString(org.mockito.ArgumentMatchers.eq(1), stored.capture());
        assertThat(stored.getValue()).startsWith("enc:v1:v1:").doesNotContain("110101");

        ResultSet rs = mock(ResultSet.class);
        when(rs.getString("id_card")).thenReturn(stored.getValue());
        assertThat(handler.getResult(rs, "id_card")).isEqualTo("110101199001011234");
    }

    @Test
    void nullsAndLegacyPlaintextAreReadAsIs() throws Exception {
        configure();
        ResultSet rs = mock(ResultSet.class);
        when(rs.getString("c")).thenReturn(null, "legacy");
        assertThat(handler.getResult(rs, "c")).isNull();
        assertThat(handler.getResult(rs, "c")).isEqualTo("legacy");

        PreparedStatement ps = mock(PreparedStatement.class);
        handler.setParameter(ps, 2, null, JdbcType.VARCHAR);
        verify(ps).setNull(2, java.sql.Types.VARCHAR);
    }

    @Test
    void withoutAKeyWritingFailsInsteadOfStoringPlaintext() {
        PreparedStatement ps = mock(PreparedStatement.class);
        // BaseTypeHandler 会把异常包装成 TypeException,根因是"未配置密钥"
        assertThatThrownBy(() -> handler.setParameter(ps, 1, "secret", JdbcType.VARCHAR))
                .hasRootCauseInstanceOf(IllegalStateException.class).hasStackTraceContaining("未配置数据加密密钥");
        org.mockito.Mockito.verifyNoInteractions(ps);
    }

    @Test
    void readingCiphertextWithoutAKeyFailsInsteadOfReturningGarbage() throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getString("c")).thenReturn("enc:v1:v1:AAAAAAAAAAAAAAAAAAAAAAAA");
        assertThatThrownBy(() -> handler.getResult(rs, "c")).hasRootCauseInstanceOf(IllegalStateException.class);
    }
}
