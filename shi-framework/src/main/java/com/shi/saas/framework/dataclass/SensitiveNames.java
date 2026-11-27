package com.shi.saas.framework.dataclass;

import java.util.regex.Pattern;

/**
 * 敏感字段名约定:名称含这些词的字段应当声明 {@link DataClass}。
 * 审计用它做兜底(漏标按 RESTRICTED 处理,宁可多隐藏);代码评审据此发现漏标。全项目只有这一份定义。
 */
public final class SensitiveNames {

    private static final Pattern PATTERN = Pattern.compile(
            "(?i)(password|passwd|pwd|secret|token|credential|api_?key|id_?card|mobile|phone|email)");

    private SensitiveNames() {
    }

    public static boolean matches(String fieldName) {
        return fieldName != null && PATTERN.matcher(fieldName).find();
    }
}
