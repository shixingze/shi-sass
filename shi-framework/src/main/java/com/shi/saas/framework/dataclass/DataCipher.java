package com.shi.saas.framework.dataclass;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 应用层加密(AES-256-GCM)。
 * <ul>
 *   <li>密文格式 {@code enc:v1:<keyId>:<base64url(iv ‖ 密文 ‖ tag)>};前缀明确,不会和业务数据(如 {@code $2a$} 哈希)混淆;</li>
 *   <li>每次加密随机 IV;密钥 ID 作为 AAD 参与认证,改了 ID 或密文都会解密失败;</li>
 *   <li>读取按密文里的密钥 ID 选钥,所以轮换密钥后旧数据照常可读;</li>
 *   <li>不带前缀的值原样返回(明文存量数据的过渡);带前缀但解不开一律抛异常,绝不返回乱码或空。</li>
 * </ul>
 * 未配置密钥时 {@link #configured()} 为 false,加密抛异常(宁可失败,也不静默明文存储)。
 */
public final class DataCipher {

    public static final String PREFIX = "enc:v1:";
    private static final Pattern KEY_ID = Pattern.compile("[A-Za-z0-9_-]{1,16}");
    private static final int KEY_BYTES = 32;
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final Map<String, SecretKey> keys;
    private final String activeKeyId;
    private final SecureRandom random = new SecureRandom();

    private DataCipher(Map<String, SecretKey> keys, String activeKeyId) {
        this.keys = keys;
        this.activeKeyId = activeKeyId;
    }

    /** 按配置构造并校验;配置不合法时启动失败,而不是等到第一次加密才发现。 */
    public static DataCipher from(DataClassProperties properties) {
        Map<String, SecretKey> parsed = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : properties.getKeys().entrySet()) {
            String id = e.getKey();
            if (!KEY_ID.matcher(id).matches()) {
                throw new IllegalStateException("shi.data.keys 的密钥 ID「" + id + "」不合法:只能含字母、数字、下划线、连字符,至多 16 位");
            }
            byte[] raw;
            try {
                raw = Base64.getDecoder().decode(e.getValue() == null ? "" : e.getValue().trim());
            } catch (IllegalArgumentException ex) {
                throw new IllegalStateException("shi.data.keys." + id + " 不是合法的 Base64", ex);
            }
            if (raw.length != KEY_BYTES) {
                throw new IllegalStateException("shi.data.keys." + id + " 必须是 32 字节密钥的 Base64(当前 " + raw.length + " 字节);生成:openssl rand -base64 32");
            }
            parsed.put(id, new SecretKeySpec(raw, "AES"));
        }
        if (parsed.isEmpty()) {
            return new DataCipher(Map.of(), null);
        }
        String active = properties.getActiveKey();
        if (active == null || active.isBlank()) {
            if (parsed.size() > 1) {
                throw new IllegalStateException("配置了多个数据加密密钥,必须用 shi.data.active-key 指定加密新数据用哪一个");
            }
            active = parsed.keySet().iterator().next();
        }
        if (!parsed.containsKey(active)) {
            throw new IllegalStateException("shi.data.active-key=" + active + " 没有对应的 shi.data.keys." + active);
        }
        return new DataCipher(Map.copyOf(parsed), active);
    }

    public boolean configured() {
        return activeKeyId != null;
    }

    public String activeKeyId() {
        return activeKeyId;
    }

    public static boolean isEncrypted(String stored) {
        return stored != null && stored.startsWith(PREFIX);
    }

    public String encrypt(String plaintext) {
        if (plaintext == null) {
            return null;
        }
        if (!configured()) {
            throw new IllegalStateException("未配置数据加密密钥(shi.data.keys / SHI_DATA_KEYS_<ID>),无法加密敏感数据");
        }
        try {
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, keys.get(activeKeyId), new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD(aad(activeKeyId));
            byte[] encrypted = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            byte[] packed = ByteBuffer.allocate(iv.length + encrypted.length).put(iv).put(encrypted).array();
            return PREFIX + activeKeyId + ":" + Base64.getUrlEncoder().withoutPadding().encodeToString(packed);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("加密失败", e);
        }
    }

    public String decrypt(String stored) {
        if (!isEncrypted(stored)) {
            return stored;
        }
        String rest = stored.substring(PREFIX.length());
        int colon = rest.indexOf(':');
        if (colon < 1) {
            throw new IllegalStateException("密文格式不正确");
        }
        String keyId = rest.substring(0, colon);
        SecretKey key = keys.get(keyId);
        if (key == null) {
            throw new IllegalStateException("数据由密钥「" + keyId + "」加密,但当前配置里没有这个密钥");
        }
        try {
            byte[] packed = Base64.getUrlDecoder().decode(rest.substring(colon + 1));
            if (packed.length <= IV_BYTES) {
                throw new IllegalStateException("密文长度不正确");
            }
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, packed, 0, IV_BYTES));
            cipher.updateAAD(aad(keyId));
            return new String(cipher.doFinal(packed, IV_BYTES, packed.length - IV_BYTES), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("解密失败:密钥不对或数据已被篡改", e);
        }
    }

    private static byte[] aad(String keyId) {
        return ("shi:data:v1:" + keyId).getBytes(StandardCharsets.UTF_8);
    }
}
