package com.shi.saas.framework.storage;

import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.ShiException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.util.unit.DataSize;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/** 本地存储:原子写入、摘要、大小上限、路径收敛与空目录回收。 */
class LocalFileStorageTest {

    @TempDir
    Path root;

    private LocalFileStorage storage(long maxKb) {
        return new LocalFileStorage(root, DataSize.ofKilobytes(maxKb));
    }

    @Test
    void writesReadsAndDeletesWithDigest() throws IOException {
        LocalFileStorage storage = storage(64);
        byte[] content = "hello shi 文件".getBytes(StandardCharsets.UTF_8);
        String key = StorageKeys.create(7, "txt");

        StoredFile stored = storage.write(key, new ByteArrayInputStream(content), content.length, "text/plain");

        assertThat(stored.key()).isEqualTo(key);
        assertThat(stored.size()).isEqualTo(content.length);
        assertThat(stored.sha256()).isEqualTo(sha256Hex(content));
        assertThat(storage.exists(key)).isTrue();
        assertThat(root.resolve(key)).exists();

        try (InputStream in = storage.open(key)) {
            assertThat(in.readAllBytes()).isEqualTo(content);
        }

        storage.delete(key);
        assertThat(storage.exists(key)).isFalse();
        // 删除后向上回收空目录:tenant/7/2026/10 一直到 tenant 都不应留下
        assertThat(root.resolve("tenant")).doesNotExist();
        // 根目录本身保留
        assertThat(root).exists();
    }

    @Test
    void rejectsKeysThatEscapeTheRoot() {
        LocalFileStorage storage = storage(64);
        List<String> unsafe = List.of(
                "../etc/passwd",
                "/etc/passwd",
                "tenant/1/2026/10/../../../../etc/passwd",
                "tenant/1/2026/10/not-a-uuid.txt",
                "tenant/1/2026/10/00112233445566778899aabbccddeeff.PDF");
        for (String key : unsafe) {
            assertThatExceptionOfType(ShiException.class)
                    .as("非法 key: %s", key)
                    .isThrownBy(() -> storage.exists(key))
                    .satisfies(e -> assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.BAD_REQUEST));
        }
    }

    @Test
    void abortsWhenActualBytesExceedTheLimitAndLeavesNothingBehind() throws IOException {
        LocalFileStorage storage = storage(1);
        byte[] tooBig = new byte[2048];

        assertThatExceptionOfType(ShiException.class)
                .isThrownBy(() -> storage.write(StorageKeys.create(1, "pdf"),
                        new ByteArrayInputStream(tooBig), -1, "application/pdf"))
                .satisfies(e -> assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.PAYLOAD_TOO_LARGE));

        try (Stream<Path> walk = Files.walk(root)) {
            assertThat(walk.filter(Files::isRegularFile).toList()).as("临时文件必须被清理").isEmpty();
        }
    }

    @Test
    void refusesDeclaredSizeAboveTheLimitBeforeTouchingDisk() throws IOException {
        LocalFileStorage storage = storage(1);
        assertThatExceptionOfType(ShiException.class)
                .isThrownBy(() -> storage.write(StorageKeys.create(1, "pdf"),
                        new ByteArrayInputStream(new byte[10]), 4096, "application/pdf"))
                .satisfies(e -> assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.PAYLOAD_TOO_LARGE));

        try (Stream<Path> walk = Files.walk(root)) {
            assertThat(walk.filter(Files::isRegularFile).toList()).isEmpty();
        }
    }

    @Test
    void keyCarriesTenantAndCanBeChecked() {
        String key = StorageKeys.create(42, "PNG");
        assertThat(key).startsWith("tenant/42/").endsWith(".png");
        assertThat(StorageKeys.belongsTo(key, 42)).isTrue();
        assertThat(StorageKeys.belongsTo(key, 43)).isFalse();
    }

    private static String sha256Hex(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
