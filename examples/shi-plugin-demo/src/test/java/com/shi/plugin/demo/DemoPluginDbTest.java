package com.shi.plugin.demo;

import com.shi.plugin.demo.entity.DemoGadget;
import com.shi.plugin.demo.mapper.DemoGadgetMapper;
import com.shi.plugin.demo.plugin.DemoPluginMenus;
import com.shi.plugin.demo.testapp.PluginTestApplication;
import com.shi.saas.framework.audit.AuditEnricher;
import com.shi.saas.framework.job.JobHandler;
import com.shi.saas.framework.plugin.PluginMenuContributor;
import com.shi.saas.framework.plugin.ShiPluginMenuRegistrar;
import com.shi.saas.framework.tenant.TenantContext;
import com.shi.saas.framework.tenant.TenantProperties;
import com.shi.saas.module.system.api.event.TenantCreatedEvent;
import com.shi.saas.module.system.spi.TenantInitializer;
import com.shi.saas.test.MySqlTestDatabase;
import com.shi.saas.test.RedisTestSupport;
import com.shi.saas.test.TenantIsolationVerifier;
import com.shi.saas.test.TenantSchemaLint;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import javax.sql.DataSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 插件契约的守门测试:证明"插件以 jar 形式插进来"这件事是成立的,而且不会随核心改动悄悄失效。
 *
 * <p>它替代了旧的 {@code examples/shi-demo-ext} 里的同名断言,区别在于:
 * 旧示例自己是一个 {@code @SpringBootApplication}(等于第二个应用),现在插件没有启动类,
 * 完全靠 {@code META-INF/spring/...AutoConfiguration.imports} 被宿主装配——这才是要守的契约。
 */
@SpringBootTest(classes = PluginTestApplication.class, properties = {
        "shi.init-admin.password=InitAdmin-2026a",
        "shi.security.session.cookie-secure=false",
        // 任务由测试显式触发,避免调度线程干扰断言
        "shi.job.scheduler.enabled=false"
})
class DemoPluginDbTest {

    @DynamicPropertySource
    static void infrastructure(DynamicPropertyRegistry registry) {
        // 本类会启动第二个应用实例(验证违规迁移被拒),用独立库避免互相污染
        MySqlTestDatabase.registerFresh(registry);
        RedisTestSupport.register(registry, "plugin-demo");
    }

    @BeforeAll
    static void requireInfrastructure() {
        MySqlTestDatabase.assumeAvailable();
        RedisTestSupport.assumeAvailable();
    }

    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    DataSource dataSource;
    @Autowired
    TenantProperties tenantProperties;
    @Autowired
    DemoGadgetMapper gadgetMapper;
    @Autowired
    ApplicationContext context;

    /** 插件自己的迁移进的是扩展历史表,核心历史表里不应出现插件版本。 */
    @Test
    void pluginMigrationRunsInExtensionHistory() {
        List<String> ext = jdbc.queryForList(
                "SELECT version FROM flyway_schema_history_ext WHERE success = 1 AND type = 'SQL'",
                String.class);
        assertThat(ext).contains("901.0.0.001");

        Integer coreHasPlugin = jdbc.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version LIKE '901%'", Integer.class);
        assertThat(coreHasPlugin).isZero();

        Integer table = jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.tables
                WHERE table_schema = DATABASE() AND table_name = 'plugin_demo_gadget'
                """, Integer.class);
        assertThat(table).isEqualTo(1);
    }

    /** 插件的表自动纳入租户隔离:租户 1 只看得见自己的数据。 */
    @Test
    void pluginTableIsCoveredByTenantChecks() {
        assertThat(TenantSchemaLint.check(dataSource, tenantProperties)).isEmpty();

        for (long tenant : new long[]{1L, 2L}) {
            TenantContext.runAs(tenant, () -> {
                DemoGadget gadget = new DemoGadget();
                gadget.setName("gadget-of-" + tenant + "-" + System.nanoTime());
                gadget.setStatus(0);
                gadgetMapper.insert(gadget);
            });
        }

        TenantIsolationVerifier.Report report = TenantIsolationVerifier.verify(context, List.of(1L, 2L));
        assertThat(report.violations()).isEmpty();
        assertThat(report.uncovered()).doesNotContain("plugin_demo_gadget");

        TenantContext.runAs(1L, () -> {
            List<DemoGadget> visible = gadgetMapper.selectList(null);
            assertThat(visible).isNotEmpty();
            assertThat(visible).allSatisfy(g -> assertThat(g.getTenantId()).isEqualTo(1L));
        });
    }

    /** 宿主只依赖 starter、不写任何安全配置,也应该有密码编码器、初始管理员与安全链。 */
    @Test
    void starterProvidesSecurityWithoutExtraConfiguration() {
        assertThat(context.getBean(PasswordEncoder.class)).isNotNull();
        assertThat(context.getBeansOfType(SecurityFilterChain.class)).isNotEmpty();
        Integer admins = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_user WHERE tenant_id = 1 AND username = 'admin'", Integer.class);
        assertThat(admins).isEqualTo(1);
    }

    /** 插件声明的菜单被核心幂等落库,并授予平台套餐与平台管理员角色。 */
    @Test
    void pluginMenusAreRegisteredAndGranted() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, permission FROM sys_menu WHERE id IN (9100, 9101, 9102, 9103, 9104) AND deleted = 0");
        assertThat(rows).hasSize(5);
        assertThat(rows).extracting(r -> r.get("permission"))
                .contains("plugin:demo:gadget:list", "plugin:demo:gadget:create",
                        "plugin:demo:gadget:update", "plugin:demo:gadget:delete");

        Integer grantedToPackage = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_package_menu WHERE package_id = 1 AND menu_id IN (9100, 9101, 9102, 9103, 9104)",
                Integer.class);
        assertThat(grantedToPackage).isEqualTo(5);

        Integer grantedToRole = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_role_menu WHERE tenant_id = 1 AND role_id = 1 AND menu_id IN (9100, 9101, 9102, 9103, 9104)",
                Integer.class);
        assertThat(grantedToRole).isEqualTo(5);

        // 归属:插件卸载后靠它把菜单与权限点过滤掉,所以必须写对
        List<String> owners = jdbc.queryForList(
                "SELECT plugin_id FROM sys_menu WHERE id IN (9100, 9101, 9102, 9103, 9104)", String.class);
        assertThat(owners).containsOnly("demo");

        // 再跑一次注册流程:幂等,不应产生重复行
        context.getBean(ShiPluginMenuRegistrar.class).afterSingletonsInstantiated();
        Integer afterRerun = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_menu WHERE id IN (9100, 9101, 9102, 9103, 9104) AND deleted = 0",
                Integer.class);
        assertThat(afterRerun).isEqualTo(5);
    }

    /** 插件的扩展点(BEAN 即生效)与租户初始化都要真的跑起来。 */
    @Test
    void extensionPointsAreDiscoveredAndUsable() {
        assertThat(context.getBeansOfType(PluginMenuContributor.class)).isNotEmpty();
        assertThat(context.getBeansOfType(TenantInitializer.class)).isNotEmpty();
        assertThat(context.getBeansOfType(AuditEnricher.class)).isNotEmpty();
        assertThat(context.getBeansOfType(JobHandler.class)).isNotEmpty();
        assertThat(context.getBean(DemoPluginMenus.class).pluginId()).isEqualTo("demo");

        TenantInitializer initializer = context.getBean(TenantInitializer.class);
        TenantContext.runAs(999L, () ->
                initializer.initialize(new TenantCreatedEvent(999L, "demo999", "示例租户", 1L, "admin", 1L)));

        TenantContext.runAs(999L, () ->
                assertThat(gadgetMapper.selectList(null))
                        .extracting(DemoGadget::getName)
                        .contains("默认示例"));
    }

    /** 插件迁移一旦触碰核心表,启动就会被拒绝——这是"插件不越界"的硬约束。 */
    @Test
    void migrationTouchingCoreTablesIsRejectedAtStartup() {
        MySqlTestDatabase.Handle db = MySqlTestDatabase.open();
        List<String> args = new ArrayList<>(List.of(
                "--spring.datasource.url=" + db.url(),
                "--spring.datasource.username=" + db.user(),
                "--spring.datasource.password=" + db.password(),
                // 用独立的历史表与违规目录,不影响上面已迁移好的正常库内容
                "--shi.flyway.ext.locations=classpath:db/bad-ext",
                "--shi.flyway.ext.table=flyway_schema_history_bad",
                "--shi.flyway.connect-retries=0",
                // 命令行参数优先级最高,不会被 application.yml 覆盖
                "--shi.plugin.register-menus=false",
                "--server.port=0"));
        args.addAll(List.of(RedisTestSupport.arguments("plugin-demo-bad")));

        assertThatThrownBy(() -> new SpringApplicationBuilder(PluginTestApplication.class)
                .web(WebApplicationType.SERVLET)
                .run(args.toArray(String[]::new)))
                .hasStackTraceContaining("扩展迁移违反规则")
                .hasStackTraceContaining("sys_user");
    }
}
