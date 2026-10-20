package com.shi.saas.module.system.policy;

import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.ShiException;
import com.shi.saas.framework.security.SecurityProperties;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;

/** 密码策略。租户级可配置策略在 1.1.0 引入(存放在 sys_config),这里是平台默认值。 */
@Component
public class PasswordPolicy {

    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";

    private final SecurityProperties.Password rules;

    public PasswordPolicy(SecurityProperties properties) {
        this.rules = properties.getPassword();
    }

    /** 不满足策略时抛出 WEAK_PASSWORD,消息可直接展示给用户。 */
    public void validate(String password, String username) {
        if (password == null || password.length() < rules.getMinLength()) {
            throw weak("密码长度不能少于 " + rules.getMinLength() + " 位");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > rules.getMaxBytes()) {
            throw weak("密码过长(最多 " + rules.getMaxBytes() + " 字节,汉字占 3 字节)");
        }
        if (rules.isRequireLetterAndDigit()) {
            boolean letter = password.chars().anyMatch(Character::isLetter);
            boolean digit = password.chars().anyMatch(Character::isDigit);
            if (!letter || !digit) {
                throw weak("密码必须同时包含字母和数字");
            }
        }
        if (username != null && !username.isBlank() && password.equalsIgnoreCase(username)) {
            throw weak("密码不能与用户名相同");
        }
    }

    /** 生成满足策略的随机密码(20 位,去掉了容易混淆的字符)。用于初始管理员与管理员重置密码。 */
    public String generate(String username) {
        SecureRandom random = new SecureRandom();
        while (true) {
            StringBuilder sb = new StringBuilder(20);
            for (int i = 0; i < 20; i++) {
                sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
            }
            String candidate = sb.toString();
            try {
                validate(candidate, username);
                return candidate;
            } catch (RuntimeException ignored) {
                // 极小概率只含字母或只含数字,重新生成
            }
        }
    }

    private static ShiException weak(String message) {
        return new ShiException(CommonErrorCode.WEAK_PASSWORD, message);
    }
}
