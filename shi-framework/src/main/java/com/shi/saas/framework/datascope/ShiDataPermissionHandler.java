package com.shi.saas.framework.datascope;

import com.baomidou.mybatisplus.extension.plugins.handler.MultiDataPermissionHandler;
import com.shi.saas.framework.security.CurrentUser;
import com.shi.saas.framework.security.DataScopeGrant;
import com.shi.saas.framework.security.ShiPrincipal;
import com.shi.saas.framework.tenant.TenantContext;
import lombok.extern.slf4j.Slf4j;
import net.sf.jsqlparser.JSQLParserException;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.schema.Table;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * 把 {@link DataScope} 声明翻译成 SQL 条件。拼进 SQL 的只有来自登录主体的数字(部门 ID、用户 ID、租户 ID)
 * 和注解里的列名,不含任何请求参数,因此不存在注入面。
 */
@Slf4j
public class ShiDataPermissionHandler implements MultiDataPermissionHandler {

    private final Map<String, Optional<DataScope>> cache = new ConcurrentHashMap<>();
    /**
     * 用 Supplier 而不是直接注入 List:Provider 往往依赖 Mapper,而 Mapper 依赖本拦截器。
     * 在 Bean 创建期就取它们会形成循环依赖,所以推迟到第一次查询时再解析。
     */
    private final java.util.function.Supplier<List<DataScopeProvider>> providers;

    public ShiDataPermissionHandler() {
        this(List.of());
    }

    /** @param providers 扩展点,按 Bean 顺序执行;为空时退化为内置五种规则 */
    public ShiDataPermissionHandler(List<DataScopeProvider> providers) {
        this(() -> providers == null ? List.of() : providers);
    }

    public ShiDataPermissionHandler(java.util.function.Supplier<List<DataScopeProvider>> providers) {
        this.providers = providers == null ? List::of : providers;
    }

    @Override
    public Expression getSqlSegment(Table table, Expression where, String mappedStatementId) {
        DataScope scope = find(mappedStatementId).orElse(null);
        if (scope == null || !sameTable(table, scope.table())) {
            return null;
        }
        if (DataScopeBypass.active()) {
            return null;
        }
        ShiPrincipal principal = CurrentUser.principal().orElse(null);
        String builtIn = principal == null ? "1 = 0" : condition(principal, scope, alias(table));
        String sql = withProviders(builtIn, principal, scope, table, mappedStatementId);
        if (sql == null) {
            return null;
        }
        try {
            return CCJSqlParserUtil.parseCondExpression(sql);
        } catch (JSQLParserException e) {
            // 生成条件失败必须拒绝访问,不能放行
            log.error("数据权限条件解析失败,按无权限处理: {}", sql, e);
            throw new IllegalStateException("数据权限条件生成失败", e);
        }
    }

    /**
     * 把扩展点给出的条件与内置条件用 OR 合并。语义是"扩大可见范围":
     * 内置规则算出的 {@code 1 = 0}(无任何授权)可以被扩展点救回,反过来不会把已授权的数据再收窄——
     * 收窄属于业务查询的职责,混在这里会让越权问题更难发现。
     */
    private String withProviders(String builtIn, ShiPrincipal principal, DataScope scope,
                                 net.sf.jsqlparser.schema.Table table, String mappedStatementId) {
        if (principal == null || builtIn == null) {
            // builtIn == null 表示"全部数据",无需再扩大
            return builtIn;
        }
        List<DataScopeProvider> active = providers.get();
        if (active.isEmpty()) {
            return builtIn;
        }
        DataScopeRequest request = new DataScopeRequest(principal.tenantId(), principal.userId(),
                principal.deptId(), principal.dataScope(), scope.table(), alias(table), mappedStatementId);
        List<String> parts = new ArrayList<>();
        parts.add(builtIn);
        for (DataScopeProvider provider : active) {
            String extra = provider.additionalCondition(request);
            if (extra != null && !extra.isBlank()) {
                parts.add("(" + extra.trim() + ")");
            }
        }
        return parts.size() == 1 ? builtIn : "(" + String.join(" OR ", parts) + ")";
    }

    /** 返回 null 表示不需要附加条件(全部数据)。 */
    static String condition(ShiPrincipal principal, DataScope scope, String alias) {
        DataScopeGrant grant = principal.dataScope();
        if (grant.all()) {
            return null;
        }
        String dept = qualify(alias, scope.deptColumn());
        String user = scope.userColumn().isBlank() ? null : qualify(alias, scope.userColumn());
        Long deptId = principal.deptId();

        List<String> parts = new ArrayList<>();
        if (grant.types().contains(DataScopeGrant.DEPT_AND_CHILDREN) && deptId != null) {
            parts.add("(" + dept + " = " + deptId + " OR " + dept
                    + " IN (SELECT d.id FROM sys_dept d WHERE d.tenant_id = " + TenantContext.require()
                    + " AND d.deleted = 0 AND d.ancestors LIKE '%," + deptId + ",%'))");
        }
        if (grant.types().contains(DataScopeGrant.DEPT_ONLY) && deptId != null) {
            parts.add(dept + " = " + deptId);
        }
        if (grant.types().contains(DataScopeGrant.SELF_ONLY) && user != null) {
            parts.add(user + " = " + principal.userId());
        }
        if (grant.types().contains(DataScopeGrant.CUSTOM) && !grant.customDeptIds().isEmpty()) {
            parts.add(dept + " IN (" + grant.customDeptIds().stream()
                    .sorted().map(String::valueOf).collect(Collectors.joining(",")) + ")");
        }
        return parts.isEmpty() ? "1 = 0" : "(" + String.join(" OR ", parts) + ")";
    }

    private Optional<DataScope> find(String mappedStatementId) {
        return cache.computeIfAbsent(mappedStatementId, id -> {
            int dot = id.lastIndexOf('.');
            if (dot < 0) {
                return Optional.empty();
            }
            try {
                Class<?> mapper = Class.forName(id.substring(0, dot), false, Thread.currentThread().getContextClassLoader());
                String name = id.substring(dot + 1);
                for (Method method : mapper.getMethods()) {
                    if (method.getName().equals(name) && method.isAnnotationPresent(DataScope.class)) {
                        return Optional.of(method.getAnnotation(DataScope.class));
                    }
                }
            } catch (ClassNotFoundException ignored) {
                // 不是接口方法(例如 XML 自定义语句),视为未标注
            }
            return Optional.empty();
        });
    }

    private static boolean sameTable(Table table, String expected) {
        return table.getName().replace("`", "").toLowerCase(Locale.ROOT).equals(expected.toLowerCase(Locale.ROOT));
    }

    private static String alias(Table table) {
        return table.getAlias() == null ? null : table.getAlias().getName();
    }

    private static String qualify(String alias, String column) {
        return alias == null ? column : alias + "." + column;
    }
}
