package com.shi.saas.server;

import com.shi.saas.common.api.ShiException;
import com.shi.saas.framework.tenant.TenantContext;
import com.shi.saas.framework.tenant.TenantProperties;
import com.shi.saas.module.system.entity.SysDept;
import com.shi.saas.module.system.mapper.SysDeptMapper;
import com.shi.saas.test.MySqlTestDatabase;
import com.shi.saas.test.RedisTestSupport;
import com.shi.saas.test.TenantIsolationVerifier;
import com.shi.saas.test.TenantSchemaLint;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import javax.sql.DataSource;
import java.util.List;

import static com.shi.saas.test.ShiTestSecurity.asTenant;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 业务链路的端到端验证,跑在真实 MySQL + Redis 上(缺任一项则整体跳过)。
 * 以"已认证主体"的方式访问接口(登录流程本身见 {@link AuthFlowTest})。
 */
@SpringBootTest(properties = "shi.security.permit-api-docs=true")
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ShiServerDbTest {

    private static final long PLATFORM = 1L;
    private static final long TENANT_2 = 2L;
    private static final long ROOT_DEPT = 100L;
    private static final String[] DEPT_PERMISSIONS = {
            "system:dept:list", "system:dept:create", "system:dept:update", "system:dept:delete"};

    @DynamicPropertySource
    static void infrastructure(DynamicPropertyRegistry registry) {
        MySqlTestDatabase.register(registry);
        RedisTestSupport.register(registry);
    }

    @BeforeAll
    static void requireInfrastructure() {
        MySqlTestDatabase.assumeAvailable();
        RedisTestSupport.assumeAvailable();
    }

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    DataSource dataSource;
    @Autowired
    TenantProperties tenantProperties;
    @Autowired
    SysDeptMapper deptMapper;
    @Autowired
    ApplicationContext context;

    private static RequestPostProcessor as(long tenant) {
        return asTenant(tenant, DEPT_PERMISSIONS);
    }

    @Test
    @Order(1)
    void coreMigrationsAreAppliedInOrder() {
        List<String> versions = jdbc.queryForList(
                "SELECT version FROM flyway_schema_history WHERE success = 1 ORDER BY installed_rank", String.class);
        // Flyway 按数字段比较版本("1.0.0.001" 与 "1.0.0.1" 等价),因此用 MigrationVersion 比较
        assertThat(versions.stream().map(MigrationVersion::fromVersion).toList()).containsExactly(
                MigrationVersion.fromVersion("1.0.0.001"), MigrationVersion.fromVersion("1.0.0.002"),
                MigrationVersion.fromVersion("1.0.0.003"), MigrationVersion.fromVersion("1.0.0.004"),
                MigrationVersion.fromVersion("1.0.0.005"), MigrationVersion.fromVersion("1.0.0.006"),
                MigrationVersion.fromVersion("1.0.0.007"), MigrationVersion.fromVersion("1.0.0.008"),
                MigrationVersion.fromVersion("1.0.0.009"), MigrationVersion.fromVersion("1.0.0.010"),
                MigrationVersion.fromVersion("1.0.0.011"), MigrationVersion.fromVersion("1.0.0.012"),
                MigrationVersion.fromVersion("1.0.0.013"), MigrationVersion.fromVersion("1.0.0.014"),
                MigrationVersion.fromVersion("1.0.0.015"), MigrationVersion.fromVersion("1.0.0.016"),
                MigrationVersion.fromVersion("1.0.0.017"), MigrationVersion.fromVersion("1.0.0.018"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sys_menu", Integer.class)).isGreaterThan(30);
    }

    @Test
    @Order(2)
    void onlyTheStartupInitializerCreatesAnAdminAndItMustChangePassword() {
        // 迁移脚本不含任何用户;唯一的用户来自启动时的初始管理员,且强制首次改密
        var rows = jdbc.queryForList("SELECT username, must_change_password, tenant_id FROM sys_user");
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).get("username")).isEqualTo("admin");
        assertThat(((Number) rows.get(0).get("must_change_password")).intValue()).isEqualTo(1);
        assertThat(((Number) rows.get(0).get("tenant_id")).longValue()).isEqualTo(PLATFORM);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sys_user_role", Integer.class)).isEqualTo(1);
    }

    @Test
    @Order(3)
    void schemaMatchesTenantIgnoreList() {
        assertThat(TenantSchemaLint.check(dataSource, tenantProperties)).isEmpty();
    }

    @Test
    @Order(4)
    void auditLogIsAppendOnly() {
        jdbc.update("INSERT INTO sys_audit_log (id, tenant_id, module, action) VALUES (1, 1, 'm', 'a')");
        assertThatThrownBy(() -> jdbc.update("UPDATE sys_audit_log SET action = 'x' WHERE id = 1"))
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM sys_audit_log WHERE id = 1"))
                .hasMessageContaining("append-only");
    }

    @Test
    @Order(10)
    void deptLifecycleWithLogicalDeleteAllowsRecreatingTheSameName() throws Exception {
        String id = createDept(PLATFORM, "研发部");

        // 同名再建 → 唯一约束冲突(409),而不是 500
        mvc.perform(post("/api/v1/system/depts").with(as(PLATFORM))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"parentId\":" + ROOT_DEPT + ",\"name\":\"研发部\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(1002));

        // 逻辑删除:deleted 被写成本行 id
        mvc.perform(delete("/api/v1/system/depts/" + id).with(as(PLATFORM))).andExpect(status().isOk());
        Long deleted = jdbc.queryForObject("SELECT deleted FROM sys_dept WHERE id = ?", Long.class, Long.parseLong(id));
        assertThat(deleted).isEqualTo(Long.parseLong(id));

        // 逻辑删除后可以重建同名部门(验证 deleted=id 的唯一索引方案)
        assertThat(createDept(PLATFORM, "研发部")).isNotEqualTo(id);
    }

    @Test
    @Order(11)
    void createDeptComputesAncestorsAndIgnoresClientSuppliedInternalFields() throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/system/depts").with(as(PLATFORM))
                        .contentType(MediaType.APPLICATION_JSON)
                        // 客户端企图指定 id / tenantId / ancestors / deleted / status:都必须被忽略
                        .content("""
                                {"parentId":100,"name":"测试部","id":1,"tenantId":999,
                                 "ancestors":",hacked,","deleted":5,"status":1}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").isString())
                .andExpect(jsonPath("$.data.status").value(0))
                .andExpect(header().exists("X-Trace-Id"))
                .andReturn();
        String id = com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(), "$.data.id");

        var row = jdbc.queryForMap("SELECT tenant_id, ancestors, deleted, version FROM sys_dept WHERE id = ?",
                Long.parseLong(id));
        assertThat(row.get("tenant_id")).isEqualTo(PLATFORM);
        assertThat(row.get("ancestors")).isEqualTo(",100,");
        assertThat(((Number) row.get("deleted")).longValue()).isZero();
        assertThat(((Number) row.get("version")).intValue()).isZero();
    }

    @Test
    @Order(12)
    void updateOnlyTouchesProvidedFieldsAndBumpsVersion() throws Exception {
        String id = createDept(PLATFORM, "运营部");
        mvc.perform(put("/api/v1/system/depts/" + id).with(as(PLATFORM))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sort\":9}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("运营部"))
                .andExpect(jsonPath("$.data.sort").value(9));
        assertThat(jdbc.queryForObject("SELECT version FROM sys_dept WHERE id = ?", Integer.class, Long.parseLong(id)))
                .isEqualTo(1);
    }

    @Test
    @Order(13)
    void optimisticLockRejectsStaleUpdate() {
        TenantContext.runAs(PLATFORM, () -> {
            SysDept created = new SysDept();
            created.setParentId(ROOT_DEPT);
            created.setAncestors(",100,");
            created.setName("并发部");
            created.setSort(0);
            created.setStatus(0);
            deptMapper.insert(created);

            SysDept first = deptMapper.selectById(created.getId());
            SysDept second = deptMapper.selectById(created.getId());
            first.setName("先改");
            second.setName("后改");
            assertThat(deptMapper.updateById(first)).isEqualTo(1);
            assertThat(deptMapper.updateById(second)).as("基于旧版本的更新应被拒绝").isZero();
        });
    }

    @Test
    @Order(20)
    void tenantsAreIsolated() throws Exception {
        jdbc.update("INSERT INTO sys_tenant (id, code, name, package_id) VALUES (2, 'tenant2', '租户2', 1)");
        String t2Dept = TenantContext.runAs(TENANT_2, () -> {
            SysDept d = new SysDept();
            d.setParentId(0L);
            d.setAncestors(",");
            d.setName("租户2总部");
            d.setSort(0);
            d.setStatus(0);
            deptMapper.insert(d);
            return String.valueOf(d.getId());
        });

        // 租户1 读不到租户2 的部门(表现为不存在,而不是 403,避免泄漏存在性)
        mvc.perform(get("/api/v1/system/depts/" + t2Dept).with(as(PLATFORM))).andExpect(status().isNotFound());
        // 租户2 不能把部门挂到租户1 的部门下,也不能删除租户1 的部门
        mvc.perform(post("/api/v1/system/depts").with(as(TENANT_2))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"parentId\":" + ROOT_DEPT + ",\"name\":\"越权挂载\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/system/depts/" + ROOT_DEPT).with(as(TENANT_2)))
                .andExpect(status().isNotFound());

        // 列表只包含本租户
        mvc.perform(get("/api/v1/system/depts").with(as(TENANT_2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].name").value("租户2总部"));
    }

    @Test
    @Order(21)
    void everyMapperIsIsolatedAcrossTenants() {
        TenantIsolationVerifier.Report report =
                TenantIsolationVerifier.verify(context, List.of(PLATFORM, TENANT_2));
        assertThat(report.violations()).isEmpty();
        assertThat(report.uncovered()).as("sys_dept 必须有两个租户的数据,隔离才算被证明").doesNotContain("sys_dept");
    }

    @Test
    @Order(30)
    void unauthenticatedRequestsAreRejectedWithUnifiedBody() throws Exception {
        mvc.perform(get("/api/v1/system/depts"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(2000))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    @Order(31)
    void dataAccessWithoutTenantContextFailsClosed() {
        TenantContext.clear();
        assertThatThrownBy(() -> deptMapper.selectList(null))
                .hasStackTraceContaining(ShiException.class.getName());
    }

    @Test
    @Order(32)
    void validationErrorsReturnFieldMessages() throws Exception {
        mvc.perform(post("/api/v1/system/depts").with(as(PLATFORM))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"parentId\":100,\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1000))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("name")));
    }

    @Test
    @Order(40)
    void openApiAndHealthAreServed() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/system/depts']").exists());
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    private String createDept(long tenant, String name) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/system/depts").with(as(tenant))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"parentId\":" + ROOT_DEPT + ",\"name\":\"" + name + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(), "$.data.id");
    }
}
