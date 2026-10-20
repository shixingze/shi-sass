package com.shi.saas.test;

import com.shi.saas.framework.tenant.TenantProperties;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeMap;
import java.util.Map;

/**
 * 表结构与租户忽略清单的一致性检查(文档 02 第 2.4 节):
 * <ul>
 *   <li>含 tenant_id 的表不得出现在忽略清单(否则数据会跨租户可见);</li>
 *   <li>不含 tenant_id 的表必须出现在忽略清单(否则拦截器追加条件时 SQL 会因缺列失败,或说明漏了隔离)。</li>
 * </ul>
 * 新增表时忘记加 tenant_id 或忘记登记全局表,这个检查会让 CI 失败。
 */
public final class TenantSchemaLint {

    private TenantSchemaLint() {
    }

    public static List<String> check(DataSource dataSource, TenantProperties properties) {
        Set<String> ignore = new HashSet<>();
        properties.getIgnoreTables().forEach(t -> ignore.add(t.toLowerCase(Locale.ROOT)));
        String column = properties.getColumn().toLowerCase(Locale.ROOT);

        Map<String, Boolean> tables = new TreeMap<>();
        String sql = """
                SELECT t.table_name AS table_name,
                       SUM(CASE WHEN LOWER(c.column_name) = ? THEN 1 ELSE 0 END) AS has_tenant
                FROM information_schema.tables t
                LEFT JOIN information_schema.columns c
                       ON c.table_schema = t.table_schema AND c.table_name = t.table_name
                WHERE t.table_schema = DATABASE() AND t.table_type = 'BASE TABLE'
                GROUP BY t.table_name
                """;
        try (Connection connection = dataSource.getConnection();
             PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, column);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    tables.put(rs.getString("table_name").toLowerCase(Locale.ROOT), rs.getInt("has_tenant") > 0);
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("读取表结构失败", e);
        }

        List<String> violations = new ArrayList<>();
        tables.forEach((table, hasTenant) -> {
            if (table.startsWith("flyway_schema_history")) {
                return;
            }
            boolean ignored = ignore.contains(table);
            if (hasTenant && ignored) {
                violations.add("表 " + table + " 含 " + column + " 却在忽略清单中:数据会跨租户可见");
            }
            if (!hasTenant && !ignored) {
                violations.add("表 " + table + " 不含 " + column + " 且不在忽略清单中:请加租户列,或登记为全局表(需评审)");
            }
        });
        for (String ignored : ignore) {
            if (!tables.containsKey(ignored)) {
                violations.add("忽略清单中的表 " + ignored + " 在库中不存在(拼写错误或已删除?)");
            }
        }
        return violations;
    }
}
