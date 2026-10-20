package com.shi.saas.server;

import com.shi.saas.framework.security.LoginRateLimiter;
import com.shi.saas.framework.security.SessionLoginSupport;
import com.shi.saas.test.MySqlTestDatabase;
import com.shi.saas.test.RedisTestSupport;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static com.shi.saas.server.TestHttp.login;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * 认证与会话的端到端验证:真实 HTTP + 真实 MySQL + 真实 Redis,模拟浏览器(Cookie、CSRF)。
 * 本类使用独立的新库,因为其中会修改初始管理员的密码。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "shi.init-admin.password=InitAdmin-2026a",
        "shi.security.session.cookie-secure=false",
        "shi.security.session.max-per-user=2",
        "shi.security.login.ip-limit=60",
        "shi.security.login.account-limit=8",
        "shi.security.login.lock-threshold=3"
})
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AuthFlowTest {

    private static final String INIT_PASSWORD = "InitAdmin-2026a";
    private static final String GOOD_PASSWORD = "Str0ng-Passw0rd";
    private static final AtomicLong IDS = new AtomicLong(9_000_000L);

    @DynamicPropertySource
    static void infrastructure(DynamicPropertyRegistry registry) {
        MySqlTestDatabase.registerFresh(registry);
        RedisTestSupport.register(registry, "authflow");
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
    @Autowired
    SessionLoginSupport sessionSupport;
    @Autowired
    LoginRateLimiter limiter;

    private TestHttp browser() {
        TestHttp http = new TestHttp(port);
        http.fetchCsrf();
        return http;
    }

    private long createUser(String username, String password, int status, int mustChange) {
        long id = IDS.incrementAndGet();
        jdbc.update("""
                INSERT INTO sys_user (id, tenant_id, dept_id, username, password, nickname, status,
                                      must_change_password, failed_login_count)
                VALUES (?, 1, 100, ?, ?, 'Nick', ?, ?, 0)
                """, id, username, encoder.encode(password), status, mustChange);
        jdbc.update("INSERT INTO sys_user_role (tenant_id, user_id, role_id) VALUES (1, ?, 1)", id);
        return id;
    }

    private int loginLogCount(String username, String reason) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_login_log WHERE username = ? AND success = 0 AND fail_reason = ?",
                Integer.class, username, reason);
    }

    // ------------------------------------------------------------------------------------------

    @Test
    @Order(1)
    void initialAdminIsCreatedOnceWithRoleAndMustChangeFlag() {
        List<Map<String, Object>> admins = jdbc.queryForList(
                "SELECT id, password, must_change_password FROM sys_user WHERE tenant_id = 1 AND username = 'admin'");
        assertThat(admins).hasSize(1);
        assertThat((String) admins.get(0).get("password")).startsWith("{bcrypt}");   // 带算法前缀,可升级
        assertThat(((Number) admins.get(0).get("must_change_password")).intValue()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sys_user_role WHERE user_id = ? AND role_id = 1",
                Integer.class, admins.get(0).get("id"))).isEqualTo(1);
    }

    @Test
    @Order(2)
    void loginRequiresCsrfToken() {
        TestHttp http = new TestHttp(port);           // 没有先取 CSRF Cookie
        TestHttp.Response response = http.postWithCsrf("/api/v1/auth/login", login("platform", "admin", INIT_PASSWORD), false);
        assertThat(response.status()).isEqualTo(403);
        assertThat(response.code()).isEqualTo(2006);
    }

    @Test
    @Order(3)
    void firstLoginForcesPasswordChangeThenOldSessionAndOldPasswordAreDead() {
        TestHttp http = browser();

        TestHttp.Response loggedIn = http.post("/api/v1/auth/login", login("platform", "admin", INIT_PASSWORD));
        assertThat(loggedIn.status()).isEqualTo(200);
        assertThat(loggedIn.json().path("data").path("mustChangePassword").asBoolean()).isTrue();
        assertThat(loggedIn.json().path("data").path("userId").isTextual()).as("Long 以字符串返回").isTrue();

        // 会话 Cookie 属性:HttpOnly + SameSite=Lax(本测试关闭了 Secure,生产默认开启)
        String sessionCookie = loggedIn.setCookies().stream().filter(c -> c.startsWith("SHI_SESSION=")).findFirst().orElseThrow();
        assertThat(sessionCookie.toLowerCase()).contains("httponly").contains("samesite=lax");
        // CSRF Cookie 必须能被前端 JS 读取(不能是 HttpOnly)
        assertThat(loggedIn.setCookies().stream().filter(c -> c.startsWith("XSRF-TOKEN=")).findFirst().orElseThrow()
                .toLowerCase()).doesNotContain("httponly");

        // 改密前:只能访问 me / password / logout,其余一律 403 + 2005
        assertThat(http.get("/api/v1/auth/me").status()).isEqualTo(200);
        TestHttp.Response blocked = http.get("/api/v1/system/depts");
        assertThat(blocked.status()).isEqualTo(403);
        assertThat(blocked.code()).isEqualTo(2005);

        // 弱密码、错误的原密码被拒绝
        assertThat(http.post("/api/v1/auth/password",
                "{\"oldPassword\":\"" + INIT_PASSWORD + "\",\"newPassword\":\"short1\"}").code()).isEqualTo(2007);
        assertThat(http.post("/api/v1/auth/password",
                "{\"oldPassword\":\"WrongOld-12345\",\"newPassword\":\"" + GOOD_PASSWORD + "\"}").code()).isEqualTo(1000);
        assertThat(http.post("/api/v1/auth/password",
                "{\"oldPassword\":\"" + INIT_PASSWORD + "\",\"newPassword\":\"" + INIT_PASSWORD + "\"}").code()).isEqualTo(2007);

        String sessionBefore = http.cookie("SHI_SESSION").orElseThrow();
        TestHttp.Response changed = http.post("/api/v1/auth/password",
                "{\"oldPassword\":\"" + INIT_PASSWORD + "\",\"newPassword\":\"" + GOOD_PASSWORD + "\"}");
        assertThat(changed.status()).isEqualTo(200);

        // 改密后换了新的 Session ID,旧 ID 失效(防会话固定)
        String sessionAfter = http.cookie("SHI_SESSION").orElseThrow();
        assertThat(sessionAfter).isNotEqualTo(sessionBefore);
        TestHttp replay = browser();
        replay.setCookie("SHI_SESSION", sessionBefore);
        assertThat(replay.get("/api/v1/auth/me").status()).isEqualTo(401);

        // 解除限制:原来被 2005 拦下的接口现在可以访问
        assertThat(http.get("/api/v1/system/depts").status()).isEqualTo(200);
        assertThat(http.get("/api/v1/auth/me").json().path("data").path("mustChangePassword").asBoolean()).isFalse();

        // 旧密码不能再登录,新密码可以
        assertThat(browser().post("/api/v1/auth/login", login("platform", "admin", INIT_PASSWORD)).code()).isEqualTo(2002);
        TestHttp fresh = browser();
        TestHttp.Response again = fresh.post("/api/v1/auth/login", login("platform", "admin", GOOD_PASSWORD));
        assertThat(again.status()).isEqualTo(200);
        assertThat(again.json().path("data").path("mustChangePassword").asBoolean()).isFalse();
    }

    @Test
    @Order(4)
    void credentialFailuresAreIndistinguishableAndRecordedInTheLoginLog() {
        createUser("alice", GOOD_PASSWORD, 0, 0);

        TestHttp.Response noTenant = browser().post("/api/v1/auth/login", login("nosuch", "alice", GOOD_PASSWORD));
        TestHttp.Response noUser = browser().post("/api/v1/auth/login", login("platform", "ghost", GOOD_PASSWORD));
        TestHttp.Response wrongPassword = browser().post("/api/v1/auth/login", login("platform", "alice", "Wrong-Passw0rd"));

        for (TestHttp.Response r : List.of(noTenant, noUser, wrongPassword)) {
            assertThat(r.status()).isEqualTo(401);
            assertThat(r.code()).isEqualTo(2002);
        }
        assertThat(noTenant.json().path("message").asText())
                .isEqualTo(noUser.json().path("message").asText())
                .isEqualTo(wrongPassword.json().path("message").asText());

        // 真实原因只在日志里
        assertThat(loginLogCount("alice", "TENANT_NOT_FOUND")).isEqualTo(1);
        assertThat(loginLogCount("ghost", "BAD_CREDENTIALS")).isEqualTo(1);
        assertThat(loginLogCount("alice", "BAD_CREDENTIALS")).isEqualTo(1);

        // 成功也有日志,并记录 IP / 链路 ID
        assertThat(browser().post("/api/v1/auth/login", login("platform", "alice", GOOD_PASSWORD)).status()).isEqualTo(200);
        Map<String, Object> ok = jdbc.queryForMap(
                "SELECT client_ip, trace_id, tenant_id FROM sys_login_log WHERE username = 'alice' AND success = 1");
        assertThat(ok.get("client_ip")).isEqualTo("127.0.0.1");
        assertThat((String) ok.get("trace_id")).isNotBlank();
        assertThat(((Number) ok.get("tenant_id")).longValue()).isEqualTo(1L);
    }

    @Test
    @Order(5)
    void accountLocksAfterRepeatedFailuresAndLockedAccountEvenRejectsTheRightPassword() {
        long id = createUser("bob", GOOD_PASSWORD, 0, 0);

        for (int i = 0; i < 3; i++) {
            assertThat(browser().post("/api/v1/auth/login", login("platform", "bob", "Wrong-Passw0rd")).code()).isEqualTo(2002);
        }
        Map<String, Object> state = jdbc.queryForMap(
                "SELECT failed_login_count, locked_until FROM sys_user WHERE id = ?", id);
        assertThat(((Number) state.get("failed_login_count")).intValue()).isEqualTo(3);
        assertThat(state.get("locked_until")).isNotNull();

        // 锁定期间,即使密码正确也失败,且对外仍是同一个通用错误
        TestHttp.Response locked = browser().post("/api/v1/auth/login", login("platform", "bob", GOOD_PASSWORD));
        assertThat(locked.status()).isEqualTo(401);
        assertThat(locked.code()).isEqualTo(2002);
        assertThat(loginLogCount("bob", "LOCKED")).isEqualTo(1);

        // 解锁后恢复,并清零失败计数
        jdbc.update("UPDATE sys_user SET locked_until = NULL, failed_login_count = 0 WHERE id = ?", id);
        assertThat(browser().post("/api/v1/auth/login", login("platform", "bob", GOOD_PASSWORD)).status()).isEqualTo(200);
    }

    @Test
    @Order(6)
    void disabledAccountCannotLogin() {
        createUser("dina", GOOD_PASSWORD, 1, 0);
        TestHttp.Response r = browser().post("/api/v1/auth/login", login("platform", "dina", GOOD_PASSWORD));
        assertThat(r.status()).isEqualTo(401);
        assertThat(r.code()).isEqualTo(2002);
        assertThat(loginLogCount("dina", "DISABLED")).isEqualTo(1);
    }

    @Test
    @Order(7)
    void concurrentSessionsAreCappedAndTheOldestIsEvicted() throws Exception {
        createUser("carol", GOOD_PASSWORD, 0, 0);
        TestHttp first = browser();
        TestHttp second = browser();
        TestHttp third = browser();

        assertThat(first.post("/api/v1/auth/login", login("platform", "carol", GOOD_PASSWORD)).status()).isEqualTo(200);
        Thread.sleep(1100);                     // Session 创建时间精度为毫秒,拉开间隔保证"最旧"确定
        assertThat(second.post("/api/v1/auth/login", login("platform", "carol", GOOD_PASSWORD)).status()).isEqualTo(200);
        Thread.sleep(1100);
        assertThat(third.post("/api/v1/auth/login", login("platform", "carol", GOOD_PASSWORD)).status()).isEqualTo(200);

        assertThat(first.get("/api/v1/auth/me").status()).as("最旧的会话被淘汰").isEqualTo(401);
        assertThat(second.get("/api/v1/auth/me").status()).isEqualTo(200);
        assertThat(third.get("/api/v1/auth/me").status()).isEqualTo(200);
    }

    @Test
    @Order(7)
    void firstWriteRightAfterLoginWorksWithoutAnotherRoundTrip() {
        // 回归:登录响应必须携带新的 CSRF 令牌,否则前端登录后的第一个写请求会被 CSRF 校验拒绝
        createUser("frank", GOOD_PASSWORD, 0, 0);
        TestHttp http = browser();
        String before = http.cookie("XSRF-TOKEN").orElseThrow();
        assertThat(http.post("/api/v1/auth/login", login("platform", "frank", GOOD_PASSWORD)).status()).isEqualTo(200);
        assertThat(http.cookie("XSRF-TOKEN")).as("登录后仍有 CSRF Cookie").isPresent().isNotEqualTo(java.util.Optional.of(before));
        assertThat(http.post("/api/v1/auth/logout", null).status()).as("登录后立刻写操作").isEqualTo(200);
    }

    @Test
    @Order(8)
    void logoutEndsTheSession() {
        createUser("dave", GOOD_PASSWORD, 0, 0);
        TestHttp http = browser();
        assertThat(http.post("/api/v1/auth/login", login("platform", "dave", GOOD_PASSWORD)).status()).isEqualTo(200);
        String session = http.cookie("SHI_SESSION").orElseThrow();
        assertThat(http.get("/api/v1/auth/me").status()).isEqualTo(200);

        assertThat(http.post("/api/v1/auth/logout", null).status()).isEqualTo(200);
        assertThat(http.get("/api/v1/auth/me").status()).isEqualTo(401);

        TestHttp replay = browser();
        replay.setCookie("SHI_SESSION", session);
        assertThat(replay.get("/api/v1/auth/me").status()).as("登出后旧会话不可重放").isEqualTo(401);
    }

    @Test
    @Order(9)
    void administratorsCanKickEveryActiveSessionOfAUser() {
        long id = createUser("erin", GOOD_PASSWORD, 0, 0);
        TestHttp a = browser();
        TestHttp b = browser();
        assertThat(a.post("/api/v1/auth/login", login("platform", "erin", GOOD_PASSWORD)).status()).isEqualTo(200);
        assertThat(b.post("/api/v1/auth/login", login("platform", "erin", GOOD_PASSWORD)).status()).isEqualTo(200);

        assertThat(sessionSupport.kickAll(1L, id)).isEqualTo(2);
        assertThat(a.get("/api/v1/auth/me").status()).isEqualTo(401);
        assertThat(b.get("/api/v1/auth/me").status()).isEqualTo(401);
    }

    @Test
    @Order(10)
    void oversizedInputIsRejectedBeforeAnyHashing() {
        String huge = "x".repeat(129);
        TestHttp.Response r = browser().post("/api/v1/auth/login", login("platform", "alice", huge));
        assertThat(r.status()).isEqualTo(400);
        assertThat(r.code()).isEqualTo(1000);
    }

    @Test
    @Order(11)
    void securityHeadersAreSetAndNonHealthActuatorAndApiDocsAreClosed() {
        TestHttp http = new TestHttp(port);
        TestHttp.Response health = http.get("/actuator/health");
        assertThat(health.status()).isEqualTo(200);
        assertThat(health.header("Content-Security-Policy")).hasValueSatisfying(v -> assertThat(v).contains("frame-ancestors 'none'"));
        assertThat(health.header("X-Content-Type-Options")).contains("nosniff");
        assertThat(health.header("X-Frame-Options")).contains("DENY");
        assertThat(health.header("Referrer-Policy")).isPresent();
        assertThat(health.header("Permissions-Policy")).isPresent();

        assertThat(http.get("/actuator/env").status()).isEqualTo(401);
        assertThat(http.get("/v3/api-docs").status()).as("默认不暴露 API 文档").isEqualTo(401);
    }

    @Test
    @Order(99)
    void ipRateLimitingStopsCredentialStuffingAcrossManyAccounts() {
        limiter.reset("login:ip:127.0.0.1");
        try {
            int rejectedAt = -1;
            for (int i = 1; i <= 70; i++) {
                // 每次换一个用户名,排除"账号维度"限流的干扰,只测 IP 维度
                TestHttp.Response r = browser().post("/api/v1/auth/login", login("nosuch", "user" + i, "Wrong-Passw0rd"));
                if (r.status() == 429) {
                    assertThat(r.code()).isEqualTo(2003);
                    rejectedAt = i;
                    break;
                }
            }
            assertThat(rejectedAt).as("超过 IP 上限(60)后必须被限流").isEqualTo(61);
        } finally {
            limiter.reset("login:ip:127.0.0.1");
        }
    }
}
