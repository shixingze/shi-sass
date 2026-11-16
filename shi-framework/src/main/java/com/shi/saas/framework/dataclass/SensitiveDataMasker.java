package com.shi.saas.framework.dataclass;

import java.util.regex.Pattern;

/** 脱敏工具:响应与审计共用,保证两处表现一致。不可逆;格式不符时退回 {@link MaskType#PARTIAL}。 */
public final class SensitiveDataMasker {

    public static final String FULL_MASK = "******";

    private static final Pattern MOBILE = Pattern.compile("^1[3-9]\\d{9}$");
    private static final Pattern ID_CARD = Pattern.compile("^(\\d{15}|\\d{17}[\\dXx])$");
    private static final Pattern BANK_CARD = Pattern.compile("^\\d{16,19}$");

    private SensitiveDataMasker() {
    }

    /** 级别 + 声明的方式 → 实际方式。PUBLIC / INTERNAL 恒为 NONE;显式声明的方式优先。 */
    public static MaskType resolve(Level level, MaskType declared) {
        if (level == Level.PUBLIC || level == Level.INTERNAL) {
            return MaskType.NONE;
        }
        if (declared != null && declared != MaskType.DEFAULT) {
            return declared;
        }
        return level == Level.CONFIDENTIAL ? MaskType.PARTIAL : MaskType.FULL;
    }

    /**
     * 提交值是否就是当前值的脱敏回显。前端把接口返回的脱敏值原样回传时表示"不修改",
     * 业务层据此跳过该字段,避免把真实值覆盖成 {@code a***@x.com}。
     */
    public static boolean isMaskedEcho(String submitted, String current, MaskType type) {
        return submitted != null && current != null && submitted.equals(mask(current, type));
    }

    public static String mask(String value, MaskType type) {
        if (value == null || value.isEmpty() || type == null || type == MaskType.NONE || type == MaskType.DEFAULT) {
            return value;
        }
        return switch (type) {
            case FULL -> FULL_MASK;
            case MOBILE -> MOBILE.matcher(value).matches() ? value.substring(0, 3) + "****" + value.substring(7) : partial(value);
            case EMAIL -> email(value);
            case ID_CARD -> ID_CARD.matcher(value).matches()
                    ? value.substring(0, 3) + "*".repeat(value.length() - 7) + value.substring(value.length() - 4)
                    : partial(value);
            case BANK_CARD -> BANK_CARD.matcher(value).matches()
                    ? value.substring(0, 6) + "*".repeat(value.length() - 10) + value.substring(value.length() - 4)
                    : partial(value);
            default -> partial(value);
        };
    }

    /** 保留首尾各至多 2 个字符;1 个字符的值全部隐藏,免得整个值被泄露。 */
    static String partial(String value) {
        int n = value.length();
        if (n <= 1) {
            return "*";
        }
        if (n <= 4) {
            return value.charAt(0) + "*".repeat(n - 1);
        }
        return value.substring(0, 2) + "*".repeat(n - 4) + value.substring(n - 2);
    }

    private static String email(String value) {
        int at = value.indexOf('@');
        if (at < 1 || at == value.length() - 1) {
            return partial(value);
        }
        return value.charAt(0) + "***" + value.substring(at);
    }
}
