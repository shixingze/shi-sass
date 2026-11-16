package com.shi.saas.framework.storage;

import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.ShiException;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/** 扩展名解析与魔数校验:扩展名可以随便改,内容不会。 */
class FileTypesTest {

    private static final byte[] PNG = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00};
    private static final byte[] PDF = "%PDF-1.7\n".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] ZIP = {0x50, 0x4B, 0x03, 0x04, 0x14, 0x00};
    private static final byte[] OLE = {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, 0x00};
    private static final byte[] MP3_ID3 = {0x49, 0x44, 0x33, 0x04, 0x00};
    private static final byte[] MP3_FRAME = {(byte) 0xFF, (byte) 0xFB, (byte) 0x90, 0x00};

    @Test
    void parsesExtensionInLowercaseAndRejectsWeirdShapes() {
        assertThat(FileTypes.extensionOf("报表.PDF")).contains("pdf");
        assertThat(FileTypes.extensionOf("a.b.png")).contains("png");
        assertThat(FileTypes.extensionOf("README")).isEmpty();
        assertThat(FileTypes.extensionOf("trailing.")).isEmpty();
        assertThat(FileTypes.extensionOf("bad.t xt")).isEmpty();
        assertThat(FileTypes.extensionOf("with space.txt")).contains("txt");
        assertThat(FileTypes.extensionOf("a." + "x".repeat(20))).isEmpty();
        assertThat(FileTypes.extensionOf(null)).isEmpty();
    }

    @Test
    void acceptsContentMatchingTheExtension() {
        assertThat(FileTypes.requireConsistent("png", PNG)).isEqualTo("image/png");
        assertThat(FileTypes.requireConsistent("pdf", PDF)).isEqualTo("application/pdf");
        assertThat(FileTypes.requireConsistent("docx", ZIP))
                .isEqualTo("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        assertThat(FileTypes.requireConsistent("xls", OLE)).isEqualTo("application/vnd.ms-excel");
        assertThat(FileTypes.requireConsistent("mp3", MP3_ID3)).isEqualTo("audio/mpeg");
        assertThat(FileTypes.requireConsistent("mp3", MP3_FRAME)).isEqualTo("audio/mpeg");
        assertThat(FileTypes.requireConsistent("txt", "hello".getBytes(StandardCharsets.UTF_8)))
                .isEqualTo("text/plain;charset=UTF-8");
    }

    @Test
    void rejectsContentThatDoesNotMatchTheExtension() {
        assertMismatch("png", PDF);
        assertMismatch("pdf", PNG);
        assertMismatch("doc", ZIP);              // doc 是 OLE 容器,不是 zip
        assertMismatch("txt", PNG);              // 文本扩展名不允许二进制内容
        assertMismatch("txt", new byte[]{'a', 0x00, 'b'});
    }

    @Test
    void rejectsUnknownExtensions() {
        assertThatExceptionOfType(ShiException.class)
                .isThrownBy(() -> FileTypes.contentTypeOf("exe"))
                .satisfies(e -> assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.UNSUPPORTED_MEDIA_TYPE));
    }

    @Test
    void readsHeadAndRewindsTheStream() throws IOException {
        byte[] content = "0123456789".repeat(10).getBytes(StandardCharsets.US_ASCII);
        try (BufferedInputStream in = new BufferedInputStream(new ByteArrayInputStream(content))) {
            byte[] head = FileTypes.head(in);
            assertThat(head).hasSize(64);
            assertThat(in.readAllBytes()).as("校验后流必须从头开始").isEqualTo(content);
        }
    }

    @Test
    void onlyImagesAndPdfMayBeOpenedInline() {
        assertThat(FileTypes.inlineSafe("image/png")).isTrue();
        assertThat(FileTypes.inlineSafe("application/pdf")).isTrue();
        assertThat(FileTypes.inlineSafe("text/plain;charset=UTF-8")).isFalse();
        assertThat(FileTypes.inlineSafe("image/svg+xml")).isFalse();
    }

    private static void assertMismatch(String extension, byte[] content) {
        assertThatExceptionOfType(ShiException.class)
                .as("%s 与内容不符时应拒绝", extension)
                .isThrownBy(() -> FileTypes.requireConsistent(extension, content))
                .satisfies(e -> assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.UNSUPPORTED_MEDIA_TYPE));
    }
}
