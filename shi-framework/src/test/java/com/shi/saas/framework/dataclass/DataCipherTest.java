package com.shi.saas.framework.dataclass;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DataCipherTest {

    private static String key(int seed) {
        byte[] raw = new byte[32];
        for (int i = 0; i < raw.length; i++) {
            raw[i] = (byte) (seed * 31 + i);
        }
        return Base64.getEncoder().encodeToString(raw);
    }

    private static DataCipher cipher(String active, Map<String, String> keys) {
        DataClassProperties p = new DataClassProperties();
        p.setKeys(new LinkedHashMap<>(keys));
        p.setActiveKey(active);
        return DataCipher.from(p);
    }

    @Test
    void roundTripsIncludingUnicodeAndUsesAFreshIvEveryTime() {
        DataCipher c = cipher(null, Map.of("v1", key(1)));
        String text = "身份证 110101199001011234 · ✓";

        String first = c.encrypt(text);
        String second = c.encrypt(text);

        assertThat(first).startsWith("enc:v1:v1:").doesNotContain("110101").isNotEqualTo(second);
        assertThat(c.decrypt(first)).isEqualTo(text);
        assertThat(c.decrypt(second)).isEqualTo(text);
        assertThat(DataCipher.isEncrypted(first)).isTrue();
    }

    @Test
    void nullAndPlaintextPassThroughOnReadButNeverOnWriteWithoutAKey() {
        DataCipher c = cipher(null, Map.of("v1", key(1)));
        assertThat(c.encrypt(null)).isNull();
        assertThat(c.decrypt(null)).isNull();
        assertThat(c.decrypt("legacy-plaintext")).as("存量明文过渡").isEqualTo("legacy-plaintext");
        assertThat(c.decrypt("$2a$10$abcdefghijklmnopqrstuv")).as("$ 开头的哈希不会被误当成密文").startsWith("$2a$");

        DataCipher none = cipher(null, Map.of());
        assertThat(none.configured()).isFalse();
        assertThatThrownBy(() -> none.encrypt("x")).isInstanceOf(IllegalStateException.class).hasMessageContaining("未配置数据加密密钥");
    }

    @Test
    void tamperingWithTheCiphertextOrTheKeyIdIsDetected() {
        DataCipher c = cipher("v1", Map.of("v1", key(1), "v2", key(1)));   // 两个 ID 用同一把密钥:只有 AAD 不同
        String stored = c.encrypt("secret");

        String flipped = stored.substring(0, stored.length() - 2) + (stored.endsWith("A") ? "B" : "A") + stored.charAt(stored.length() - 1);
        assertThatThrownBy(() -> c.decrypt(flipped)).isInstanceOf(IllegalStateException.class).hasMessageContaining("解密失败");

        String relabelled = stored.replace("enc:v1:v1:", "enc:v1:v2:");
        assertThatThrownBy(() -> c.decrypt(relabelled)).as("改密钥 ID 会让认证失败").isInstanceOf(IllegalStateException.class);

        assertThatThrownBy(() -> c.decrypt("enc:v1:v1:AAAA")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> c.decrypt("enc:v1:nocolon")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rotationOldDataStaysReadableAndNewDataUsesTheActiveKey() {
        DataCipher old = cipher(null, Map.of("v1", key(1)));
        String legacy = old.encrypt("old-secret");

        DataCipher rotated = cipher("v2", Map.of("v1", key(1), "v2", key(2)));
        assertThat(rotated.decrypt(legacy)).isEqualTo("old-secret");
        String fresh = rotated.encrypt("new-secret");
        assertThat(fresh).startsWith("enc:v1:v2:");

        DataCipher withoutOldKey = cipher(null, Map.of("v2", key(2)));
        assertThat(withoutOldKey.decrypt(fresh)).isEqualTo("new-secret");
        assertThatThrownBy(() -> withoutOldKey.decrypt(legacy)).hasMessageContaining("v1");
    }

    @Test
    void invalidConfigurationFailsAtStartupWithAnActionableMessage() {
        assertThatThrownBy(() -> cipher(null, Map.of("v1", "not base64!!"))).hasMessageContaining("Base64");
        assertThatThrownBy(() -> cipher(null, Map.of("v1", Base64.getEncoder().encodeToString("short".getBytes(StandardCharsets.UTF_8)))))
                .hasMessageContaining("32 字节");
        assertThatThrownBy(() -> cipher(null, Map.of("bad id", key(1)))).hasMessageContaining("不合法");
        assertThatThrownBy(() -> cipher(null, Map.of("v1", key(1), "v2", key(2)))).hasMessageContaining("active-key");
        assertThatThrownBy(() -> cipher("v9", Map.of("v1", key(1)))).hasMessageContaining("v9");
    }

    @Test
    void configurationErrorsNeverEchoTheKeyMaterial() {
        String secret = key(7);
        assertThatThrownBy(() -> cipher("nope", Map.of("v1", secret))).hasMessageNotContaining(secret);
        assertThatThrownBy(() -> cipher(null, Map.of("v1", "AAAA"))).hasMessageNotContaining("AAAA ");
    }
}
