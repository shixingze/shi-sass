package com.shi.saas.framework.tenant;

import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;

import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/** 把租户条件注入所有走 MyBatis 的 SQL;全局表在忽略清单中。 */
public class ShiTenantLineHandler implements TenantLineHandler {

    private final String column;
    private final Set<String> ignoreTables;

    public ShiTenantLineHandler(TenantProperties properties) {
        this.column = properties.getColumn();
        this.ignoreTables = properties.getIgnoreTables().stream()
                .map(t -> t.toLowerCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public Expression getTenantId() {
        // 无租户上下文时抛异常,不放行
        return new LongValue(TenantContext.require());
    }

    @Override
    public String getTenantIdColumn() {
        return column;
    }

    @Override
    public boolean ignoreTable(String tableName) {
        String name = tableName.replace("`", "").toLowerCase(Locale.ROOT);
        return ignoreTables.contains(name) || name.startsWith("flyway_schema_history");
    }
}
