package com.shi.saas.server;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shi.saas.test.MySqlTestDatabase;
import com.shi.saas.test.RedisTestSupport;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import static com.shi.saas.server.TestHttp.login;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * 系统管理接口测试的公共夹具。真实 HTTP + 真实 MySQL + 真实 Redis,模拟浏览器(Cookie、CSRF)。
 * <p>所有子类共享同一个 Spring 上下文和同一个新库,因此夹具只创建一次,各测试用例使用各自唯一的名称,
 * 断言不依赖"库里恰好有多少行"。
 *
 * <pre>
 * 平台租户(1)          部门:100 总部 ── 8101 甲 ── 8103 甲-子
 *                                    └─ 8102 乙
 *   boss      (100)  租户管理员(内置角色 1,拥有套餐内全部权限,全部数据)
 *   limited   (8101) 角色 r_limited:用户/角色/部门管理的大部分权限,数据范围「本部门及以下」
 *   peer      (8101) 内置租户管理员角色:权限高于 limited,用来验证"不能管理权限更高的用户"
 *   a1 (8101), a3 (8103), b1 (8102):普通被管理对象,无角色
 * 租户 10(小套餐 900)  t10admin:套餐内全部权限(含字典、参数),用来验证套餐上限、租户隔离、全局数据只读
 * </pre>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "shi.init-admin.password=InitAdmin-2026a",
        "shi.security.session.cookie-secure=false",
        "shi.security.session.max-per-user=30",
        // 数据加密密钥(仅测试用):敏感参数加密存储需要
        "shi.data.keys.t1="+AdminTestBase.TEST_DATA_KEY,
        "shi.data.active-key=t1",
        // 本类会从同一个 IP 登录很多次,放宽限流(限流本身由 AuthFlowTest 验证)
        "shi.security.login.ip-limit=100000",
        "shi.security.login.account-limit=100000",
        // 定时任务由测试显式触发(租户到期扫描直接调用 sweep()),关闭自动调度以免与断言抢时间
        "shi.job.scheduler.enabled=false"
})
@AutoConfigureMockMvc
abstract class AdminTestBase {

    static final String PASSWORD = "Str0ng-Passw0rd";
    /** 32 字节密钥的 Base64(仅测试用)。 */
    static final String TEST_DATA_KEY = "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=";
    static final ObjectMapper JSON = new ObjectMapper();
    private static final AtomicLong IDS = new AtomicLong(8_500_000L);
    private static final Set<String> SEEDED = ConcurrentHashMap.newKeySet();

    static final long[] T10_PACKAGE_MENUS = {
            1001, 1101, 1102, 1104,
            1002, 1201, 1202, 1203, 1204,
            1003,
            1004, 1401, 1402, 1403,
            1005, 1501, 1502, 1503};

    static final long DEPT_ROOT = 100L;
    static final long DEPT_A = 8101L;
    static final long DEPT_B = 8102L;
    static final long DEPT_A_CHILD = 8103L;
    static final long TENANT_ADMIN_ROLE = 1L;

    @DynamicPropertySource
    static void infrastructure(DynamicPropertyRegistry registry) {
        MySqlTestDatabase.registerFresh(registry);
        RedisTestSupport.register(registry, "admin");
    }

    @BeforeAll
    static void requireInfrastructure() {
        MySqlTestDatabase.assumeAvailable();
        RedisTestSupport.assumeAvailable();
    }

    @LocalServerPort
    int port;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    PasswordEncoder encoder;

    long boss;
    long limited;
    long peer;
    long a1;
    long a3;
    long b1;
    long t10admin;
    long limitedRole;

    @BeforeEach
    void seedFixtures() {
        String key = jdbc.queryForObject("SELECT DATABASE()", String.class);
        if (SEEDED.add(key)) {
            doSeed();
        }
        boss = userId("boss", 1);
        limited = userId("limited", 1);
        peer = userId("peer", 1);
        a1 = userId("a1", 1);
        a3 = userId("a3", 1);
        b1 = userId("b1", 1);
        t10admin = userId("t10admin", 10);
        limitedRole = jdbc.queryForObject("SELECT id FROM sys_role WHERE tenant_id = 1 AND code = 'r_limited'", Long.class);
    }

    private void doSeed() {
        dept(DEPT_A, 1, DEPT_ROOT, ",100,", "甲");
        dept(DEPT_B, 1, DEPT_ROOT, ",100,", "乙");
        dept(DEPT_A_CHILD, 1, DEPT_A, ",100,8101,", "甲-子");

        long rLimited = role(1, "r_limited", 2, 1001, 1101, 1102, 1103, 1104, 1105, 1106, 1107,
                1002, 1201, 1202, 1204, 1003);
        insertUser("boss", 1, DEPT_ROOT, TENANT_ADMIN_ROLE);
        insertUser("limited", 1, DEPT_A, rLimited);
        insertUser("peer", 1, DEPT_A, TENANT_ADMIN_ROLE);
        insertUser("a1", 1, DEPT_A);
        insertUser("a3", 1, DEPT_A_CHILD);
        insertUser("b1", 1, DEPT_B);

        // 租户 10:套餐 900 含 用户(列表/新增/修改/重置密码)、角色(列表/增删改/分配权限)、部门列表、
        // 字典(增删改查)、参数(增删改查);不含菜单管理、租户管理、安全体检,也没有用户启停/删除/分配角色/强制下线
        jdbc.update("INSERT INTO sys_tenant_package (id, name) VALUES (900, 'pkg-small')");
        long[] packageMenus = T10_PACKAGE_MENUS;
        for (long menu : packageMenus) {
            jdbc.update("INSERT INTO sys_package_menu (package_id, menu_id) VALUES (900, ?)", menu);
        }
        jdbc.update("INSERT INTO sys_tenant (id, code, name, package_id) VALUES (10, 't10', 'T10', 900)");
        dept(8201, 10, 0, ",", "t10-root");
        long t10Role = role(10, "t10_admin", 1, packageMenus);
        insertUser("t10admin", 10, 8201, t10Role);
    }

    // ------------------------------------------------------------------ 夹具工具

    long userId(String username, long tenant) {
        return jdbc.queryForObject("SELECT id FROM sys_user WHERE tenant_id = ? AND username = ?", Long.class, tenant, username);
    }

    void dept(long id, long tenant, long parent, String ancestors, String name) {
        jdbc.update("INSERT INTO sys_dept (id, tenant_id, parent_id, ancestors, name, sort, status) VALUES (?, ?, ?, ?, ?, 0, 0)",
                id, tenant, parent, ancestors, name);
    }

    /** 创建一个自定义角色(测试夹具,绕过接口校验)并授予菜单。 */
    long role(long tenant, String code, int dataScope, long... menuIds) {
        long id = IDS.incrementAndGet();
        jdbc.update("INSERT INTO sys_role (id, tenant_id, code, name, type, data_scope, status) VALUES (?, ?, ?, ?, 2, ?, 0)",
                id, tenant, code, code, dataScope);
        for (long menu : menuIds) {
            jdbc.update("INSERT INTO sys_role_menu (tenant_id, role_id, menu_id) VALUES (?, ?, ?)", tenant, id, menu);
        }
        return id;
    }

    long insertUser(String username, long tenant, long deptId, long... roleIds) {
        long id = IDS.incrementAndGet();
        jdbc.update("""
                INSERT INTO sys_user (id, tenant_id, dept_id, username, password, nickname, status, must_change_password, failed_login_count)
                VALUES (?, ?, ?, ?, ?, ?, 0, 0, 0)
                """, id, tenant, deptId, username, encoder.encode(PASSWORD), username);
        for (long role : roleIds) {
            jdbc.update("INSERT INTO sys_user_role (tenant_id, user_id, role_id) VALUES (?, ?, ?)", tenant, id, role);
        }
        return id;
    }

    // ------------------------------------------------------------------ HTTP 工具

    /** 以指定租户编码 + 用户名登录,返回已带会话与 CSRF 的"浏览器"。 */
    TestHttp loginAs(String tenantCode, String username) {
        return loginAs(tenantCode, username, PASSWORD);
    }

    TestHttp loginAs(String tenantCode, String username, String password) {
        TestHttp http = new TestHttp(port);
        http.fetchCsrf();
        TestHttp.Response response = http.post("/api/v1/auth/login", login(tenantCode, username, password));
        assertThat(response.status()).as("登录 %s: %s", username, response.body()).isEqualTo(200);
        return http;
    }

    TestHttp platform(String username) {
        return loginAs("platform", username);
    }

    static String body(Object... keyValues) {
        java.util.Map<String, Object> map = new java.util.LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            map.put((String) keyValues[i], keyValues[i + 1]);
        }
        try {
            return JSON.writeValueAsString(map);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    static long idOf(TestHttp.Response response, String path) {
        JsonNode node = response.json();
        for (String part : path.split("\\.")) {
            node = node.path(part);
        }
        assertThat(node.isMissingNode()).as("响应缺少 %s: %s", path, response.body()).isFalse();
        return Long.parseLong(node.asText());
    }

    static List<Long> ids(TestHttp.Response response, String arrayPath) {
        JsonNode node = response.json();
        for (String part : arrayPath.split("\\.")) {
            node = node.path(part);
        }
        List<Long> result = new ArrayList<>();
        node.forEach(n -> result.add(Long.parseLong(n.path("id").asText())));
        return result;
    }

    static List<String> texts(TestHttp.Response response, String arrayPath, String field) {
        JsonNode node = response.json();
        for (String part : arrayPath.split("\\.")) {
            node = node.path(part);
        }
        List<String> result = new ArrayList<>();
        node.forEach(n -> result.add(n.path(field).asText()));
        return result;
    }

    int count(String sql, Object... args) {
        Integer value = jdbc.queryForObject(sql, Integer.class, args);
        return value == null ? 0 : value;
    }

    Map<String, Object> row(String sql, Object... args) {
        return jdbc.queryForMap(sql, args);
    }
}
