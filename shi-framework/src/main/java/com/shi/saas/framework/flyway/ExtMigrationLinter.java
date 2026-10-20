package com.shi.saas.framework.flyway;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 扩展迁移静态检查:扩展脚本不得创建、修改、删除或写入 {@code sys_} 前缀的核心表。
 * <p>这是基于文本的启发式检查(先剥离注释与字符串字面量),用于尽早拦截误操作,
 * 不能替代代码评审与数据库账号权限控制。
 */
public final class ExtMigrationLinter {

    private static final Pattern SYS_TABLE = Pattern.compile("\\bsys_[a-z0-9_]*");
    private static final Pattern MUTATING = Pattern.compile(
            "^(alter|drop|truncate|rename|insert|replace|update|delete|create|grant|revoke)\\b.*");

    private ExtMigrationLinter() {
    }

    /**
     * @param scripts 脚本名 → 脚本内容
     * @return 违规描述列表,为空表示通过
     */
    public static List<String> lint(Map<String, String> scripts) {
        List<String> violations = new ArrayList<>();
        new TreeMap<>(scripts).forEach((name, sql) -> {
            for (String statement : split(strip(sql))) {
                String normalized = statement.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
                if (normalized.isEmpty() || !MUTATING.matcher(normalized).matches()) {
                    continue;
                }
                Matcher matcher = SYS_TABLE.matcher(normalized.replace("`", ""));
                if (matcher.find()) {
                    violations.add(name + ": 扩展脚本不得操作核心表 " + matcher.group()
                            + " —— 语句: " + abbreviate(normalized));
                }
            }
        });
        return violations;
    }

    /** 去掉注释(-- 、# 、/* *&#47;)与字符串字面量,避免注释文本里的表名造成误报。 */
    static String strip(String sql) {
        StringBuilder out = new StringBuilder(sql.length());
        int i = 0;
        int n = sql.length();
        while (i < n) {
            char c = sql.charAt(i);
            char next = i + 1 < n ? sql.charAt(i + 1) : '\0';
            if (c == '-' && next == '-' && (i + 2 >= n || Character.isWhitespace(sql.charAt(i + 2)))) {
                i = skipLine(sql, i);
            } else if (c == '#') {
                i = skipLine(sql, i);
            } else if (c == '/' && next == '*') {
                int end = sql.indexOf("*/", i + 2);
                i = end < 0 ? n : end + 2;
                out.append(' ');
            } else if (c == '\'' || c == '"') {
                i = skipString(sql, i, c);
                out.append("''");
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString();
    }

    private static int skipLine(String sql, int from) {
        int end = sql.indexOf('\n', from);
        return end < 0 ? sql.length() : end;
    }

    private static int skipString(String sql, int from, char quote) {
        int i = from + 1;
        while (i < sql.length()) {
            char c = sql.charAt(i);
            if (c == '\\') {
                i += 2;
            } else if (c == quote) {
                if (i + 1 < sql.length() && sql.charAt(i + 1) == quote) {
                    i += 2;
                } else {
                    return i + 1;
                }
            } else {
                i++;
            }
        }
        return sql.length();
    }

    private static List<String> split(String sql) {
        List<String> parts = new ArrayList<>();
        for (String part : sql.split(";")) {
            if (!part.isBlank()) {
                parts.add(part);
            }
        }
        return parts;
    }

    private static String abbreviate(String s) {
        return s.length() <= 120 ? s : s.substring(0, 117) + "...";
    }
}
