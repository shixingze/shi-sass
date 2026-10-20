package com.shi.saas.test;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.TableInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.shi.saas.framework.tenant.TenantContext;
import com.shi.saas.framework.tenant.TenantProperties;
import org.springframework.context.ApplicationContext;
import org.springframework.core.ResolvableType;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 租户隔离验证:遍历容器里<b>所有</b> {@link BaseMapper}(含使用者扩展项目自己的 Mapper),
 * 分别以每个租户身份执行 {@code selectCount(null)},并与"绕过 MyBatis 直接用 JDBC 统计该租户的行数"对比。
 * 两者不一致,说明拦截器没有生效(例如自定义 SQL 漏掉了租户条件)。
 * <p>调用方需要先为至少两个租户准备数据,否则报告里的 {@code uncovered} 会列出无法证明隔离的表。
 */
public final class TenantIsolationVerifier {

    private TenantIsolationVerifier() {
    }

    public record Report(List<String> violations, List<String> uncovered) {
        public boolean ok() {
            return violations.isEmpty();
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static Report verify(ApplicationContext context, List<Long> tenantIds) {
        TenantProperties properties = context.getBean(TenantProperties.class);
        DataSource dataSource = context.getBean(DataSource.class);
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        String tenantColumn = properties.getColumn();

        List<String> violations = new ArrayList<>();
        List<String> uncovered = new ArrayList<>();

        Map<String, BaseMapper> mappers = context.getBeansOfType(BaseMapper.class);
        for (Map.Entry<String, BaseMapper> entry : mappers.entrySet()) {
            BaseMapper mapper = entry.getValue();
            Class<?> entityClass = entityClassOf(mapper);
            if (entityClass == null) {
                continue;
            }
            TableInfo tableInfo = TableInfoHelper.getTableInfo(entityClass);
            if (tableInfo == null) {
                continue;
            }
            String table = tableInfo.getTableName().replace("`", "");
            if (properties.getIgnoreTables().stream().anyMatch(t -> t.equalsIgnoreCase(table))) {
                continue;
            }
            boolean logicDelete = tableInfo.isWithLogicDelete();
            String logicSql = logicDelete ? " AND " + tableInfo.getLogicDeleteFieldInfo().getColumn() + " = 0" : "";

            Long total = jdbc.queryForObject("SELECT COUNT(*) FROM `" + table + "` WHERE 1=1" + logicSql, Long.class);
            boolean touched = false;
            for (Long tenantId : tenantIds) {
                java.util.function.Supplier<Long> count = () -> ((Number) mapper.selectCount(null)).longValue();
                long viaMapper = TenantContext.runAs(tenantId, count);
                Long viaJdbc = jdbc.queryForObject(
                        "SELECT COUNT(*) FROM `" + table + "` WHERE `" + tenantColumn + "` = ?" + logicSql,
                        Long.class, tenantId);
                long expected = viaJdbc == null ? 0 : viaJdbc;
                if (viaMapper != expected) {
                    violations.add(String.format(Locale.ROOT,
                            "%s(%s): 租户 %d 经 Mapper 查到 %d 行,直接统计应为 %d 行",
                            entry.getKey(), table, tenantId, viaMapper, expected));
                }
                if (expected > 0) {
                    touched = true;
                }
            }
            if (total == null || total == 0 || !touched || everyRowBelongsToOneTenant(jdbc, table, tenantColumn, logicSql)) {
                uncovered.add(table);
            }
        }
        return new Report(violations, uncovered);
    }

    private static boolean everyRowBelongsToOneTenant(JdbcTemplate jdbc, String table, String column, String logicSql) {
        Long distinct = jdbc.queryForObject(
                "SELECT COUNT(DISTINCT `" + column + "`) FROM `" + table + "` WHERE 1=1" + logicSql, Long.class);
        return distinct == null || distinct < 2;
    }

    private static Class<?> entityClassOf(Object mapperBean) {
        for (Class<?> type : mapperBean.getClass().getInterfaces()) {
            if (BaseMapper.class.isAssignableFrom(type)) {
                Class<?> resolved = ResolvableType.forClass(type).as(BaseMapper.class).getGeneric(0).resolve();
                if (resolved != null) {
                    return resolved;
                }
            }
        }
        return null;
    }
}
