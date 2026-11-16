package com.shi.demo.ext;

import com.shi.demo.ext.entity.DemoNote;
import com.shi.demo.ext.ext.DemoTenantCreatedListener;
import com.shi.demo.ext.mapper.DemoNoteMapper;
import com.shi.saas.framework.audit.AuditEnricher;
import com.shi.saas.framework.tenant.TenantContext;
import com.shi.saas.framework.tenant.TenantProperties;
import com.shi.saas.module.system.api.event.TenantCreatedEvent;
import com.shi.saas.module.system.spi.TenantInitializer;
import com.shi.saas.test.MySqlTestDatabase;
import com.shi.saas.test.RedisTestSupport;
import com.shi.saas.test.TenantIsolationVerifier;
import com.shi.saas.test.TenantSchemaLint;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import javax.sql.DataSource;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 证明"依赖而非 fork"的扩展模型可行:本项目只依赖 starter,
 * 核心迁移与扩展迁移各用一张历史表,扩展表自动纳入租户隔离检查,
 * 并且无需任何额外配置就获得了认证、会话等基础设施(starter 的默认值)。
 */
@SpringBootTest
class DemoExtDbTest {

    @DynamicPropertySource
    static void infrastructure(DynamicPropertyRegistry registry) {
        MySqlTestDatabase.register(registry);
        RedisTestSupport.register(registry, "demo");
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
    DemoNoteMapper noteMapper;
    @Autowired
    ApplicationContext context;

    @Test
    void coreAndExtensionHistoriesAreSeparate() {
        Integer core = jdbc.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE success = 1", Integer.class);
        // 扩展历史表首次创建时会有一行 BASELINE(版本 0),只统计真正执行的 SQL 迁移
        List<String> ext = jdbc.queryForList(
                "SELECT version FROM flyway_schema_history_ext WHERE success = 1 AND type = 'SQL' ORDER BY installed_rank",
                String.class);
        assertThat(core).isEqualTo(17);   // 核心迁移 001-017
        assertThat(ext.stream().map(MigrationVersion::fromVersion).toList())
                .containsExactly(MigrationVersion.fromVersion("1.0.0.001"));
    }

    @Test
    void extensionTableIsCoveredByTenantChecks() {
        assertThat(TenantSchemaLint.check(dataSource, tenantProperties)).isEmpty();

        for (long tenant : new long[]{1L, 2L}) {
            TenantContext.runAs(tenant, () -> {
                DemoNote note = new DemoNote();
                note.setTitle("note-of-" + tenant);
                noteMapper.insert(note);
            });
        }
        TenantIsolationVerifier.Report report = TenantIsolationVerifier.verify(context, List.of(1L, 2L));
        assertThat(report.violations()).isEmpty();
        assertThat(report.uncovered()).doesNotContain("demo_note");

        // 租户1 只能看到自己的备注
        TenantContext.runAs(1L, () -> {
            List<DemoNote> visible = noteMapper.selectList(null);
            assertThat(visible).extracting(DemoNote::getTitle).containsExactly("note-of-1");
        });
    }

    @Test
    void starterProvidesAuthenticationWithoutExtraConfiguration() {
        // 扩展项目没有写任何安全配置,却已经有了密码编码器、初始管理员和受保护的 /api/**
        assertThat(context.getBean(org.springframework.security.crypto.password.PasswordEncoder.class)).isNotNull();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_user WHERE tenant_id = 1 AND username = 'admin'", Integer.class)).isEqualTo(1);
    }

    @Test
    void extensionMigrationThatTouchesCoreTablesIsRejectedAtStartup() {
        MySqlTestDatabase.Handle db = MySqlTestDatabase.open();
        List<String> args = new ArrayList<>(List.of(
                "--spring.datasource.url=" + db.url(),
                "--spring.datasource.username=" + db.user(),
                "--spring.datasource.password=" + db.password(),
                // 使用独立的历史表和违规目录,不影响上面已迁移好的正常库内容
                "--shi.flyway.ext.locations=classpath:db/bad-ext",
                "--shi.flyway.ext.table=flyway_schema_history_bad",
                "--shi.flyway.connect-retries=0",
                "--server.port=0"));
        args.addAll(List.of(RedisTestSupport.arguments("demo-bad")));

        // 注意:SpringApplicationBuilder.properties() 是最低优先级,会被 application.yml 盖掉,
        // 所以这里必须用命令行参数(最高优先级)传入
        assertThatThrownBy(() -> new SpringApplicationBuilder(DemoExtApplication.class)
                .web(WebApplicationType.SERVLET)
                .run(args.toArray(String[]::new)))
                .hasStackTraceContaining("扩展迁移违反规则")
                .hasStackTraceContaining("sys_user");
    }

    @Test
    void extensionPointsAreDiscoveredAndUsable() {
        // 扩展点靠"声明为 Bean"生效,不需要任何注册表
        assertThat(context.getBeansOfType(TenantInitializer.class)).isNotEmpty();
        assertThat(context.getBeansOfType(AuditEnricher.class)).isNotEmpty();
        // ApplicationEventPublisher 是容器本身,不是注册的 Bean;验证事件监听器被发现即可
        assertThat(context.getBeansOfType(DemoTenantCreatedListener.class)).isNotEmpty();

        // 初始化器在租户上下文里写扩展表:tenant_id 由核心的拦截器自动填充
        TenantInitializer initializer = context.getBean(TenantInitializer.class);
        TenantContext.runAs(99L, () ->
                initializer.initialize(new TenantCreatedEvent(99L, "demo99", "演示租户", 1L, "admin", 1L)));

        TenantContext.runAs(99L, () -> assertThat(noteMapper.selectList(null))
                .extracting(DemoNote::getTitle).containsExactly("welcome-demo99"));
    }
}
