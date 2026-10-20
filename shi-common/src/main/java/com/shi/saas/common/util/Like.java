package com.shi.saas.common.util;

/** LIKE 查询的关键字处理:转义通配符,避免用户输入 % 或 _ 变成"匹配全部"。 */
public final class Like {

    private Like() {
    }

    /** 空白返回 null(表示不过滤)。 */
    public static String escape(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return null;
        }
        return keyword.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
