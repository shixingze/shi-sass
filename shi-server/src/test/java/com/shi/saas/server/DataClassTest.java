package com.shi.saas.server;

import com.shi.saas.framework.dataclass.DataCipher;
import com.shi.saas.framework.tenant.TenantContext;
import com.shi.saas.module.system.service.ConfigService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

/** 数据分级端到端:响应默认脱敏、明文只能走审计过的专用接口、敏感参数加密落库。 */
class DataClassTest extends AdminTestBase {

    private static final String USERS = "/api/v1/system/users";
    private static final String CONFIGS = "/api/v1/system/configs";
    private static final AtomicBoolean FIXTURE = new AtomicBoolean();

    @Autowired
    ConfigService configService;
    @Autowired
    DataCipher cipher;

    private long createUser(TestHttp http, String username, String email, String mobile) {
        TestHttp.Response r = http.post(USERS, body("username", username, "password", PASSWORD, "nickname", username,
                "deptId", DEPT_A, "email", email, "mobile", mobile));
        assertThat(r.status()).as(r.body()).isEqualTo(200);
        return idOf(r, "data.id");
    }

    // ------------------------------------------------------------------ 响应脱敏

    @Test
    void contactDetailsAreMaskedInEveryUserResponseButStoredInPlaintext() {
        TestHttp http = platform("boss");
        TestHttp.Response created = http.post(USERS, body("username", "dc_u1", "password", PASSWORD, "nickname", "脱敏一",
                "deptId", DEPT_A, "email", "dc.one@example.com", "mobile", "13866660001"));
        assertThat(created.status()).as(created.body()).isEqualTo(200);
        long id = idOf(created, "data.id");

        TestHttp.Response detail = http.get(USERS + "/" + id);
        TestHttp.Response list = http.get(USERS + "?keyword=dc_u1");
        TestHttp.Response updated = http.put(USERS + "/" + id, body("nickname", "脱敏一(改)"));
        for (TestHttp.Response r : new TestHttp.Response[]{created, detail, list, updated}) {
            assertThat(r.body()).doesNotContain("dc.one@example.com").doesNotContain("13866660001");
        }
        assertThat(detail.json().path("data").path("email").asText()).isEqualTo("d***@example.com");
        assertThat(detail.json().path("data").path("mobile").asText()).isEqualTo("138****0001");
        assertThat(row("SELECT email, mobile FROM sys_user WHERE id = ?", id))
                .containsEntry("email", "dc.one@example.com").containsEntry("mobile", "13866660001");
    }

    @Test
    void submittingTheMaskedEmailBackDoesNotOverwriteTheRealOne() {
        TestHttp http = platform("boss");
        long id = createUser(http, "dc_u2", "dc.two@example.com", "13866660002");
        String masked = http.get(USERS + "/" + id).json().path("data").path("email").asText();

        TestHttp.Response echoed = http.put(USERS + "/" + id, body("nickname", "回显", "email", masked));

        assertThat(echoed.status()).as(echoed.body()).isEqualTo(200);
        assertThat(row("SELECT email FROM sys_user WHERE id = ?", id).get("email")).isEqualTo("dc.two@example.com");
        // 提交真正不同的邮箱则正常修改
        assertThat(http.put(USERS + "/" + id, body("email", "dc.two.new@example.com")).status()).isEqualTo(200);
        assertThat(row("SELECT email FROM sys_user WHERE id = ?", id).get("email")).isEqualTo("dc.two.new@example.com");
    }

    @Test
    void theOneTimePasswordOfAResetIsStillReturnedBecauseItsMaskingIsExplicitlyOff() {
        TestHttp http = platform("boss");
        long id = createUser(http, "dc_u3", "dc.three@example.com", "13866660003");

        TestHttp.Response reset = http.post(USERS + "/" + id + "/reset-password", "{}");

        assertThat(reset.status()).as(reset.body()).isEqualTo(200);
        String generated = reset.json().path("data").path("generatedPassword").asText();
        assertThat(generated).isNotBlank().doesNotContain("*");
        // 并且能用它登录(首次登录要求改密)
        assertThat(loginAs("platform", "dc_u3", generated)).isNotNull();
    }

    // ------------------------------------------------------------------ 明文只能走专门的接口

    @Test
    void plaintextIsOnlyAvailableThroughTheAuditedSensitiveEndpoint() {
        TestHttp http = platform("boss");
        long id = createUser(http, "dc_u4", "dc.four@example.com", "13866660004");

        TestHttp.Response sensitive = http.get(USERS + "/" + id + "/sensitive");

        assertThat(sensitive.status()).as(sensitive.body()).isEqualTo(200);
        assertThat(sensitive.json().path("data").path("email").asText()).isEqualTo("dc.four@example.com");
        assertThat(sensitive.json().path("data").path("mobile").asText()).isEqualTo("13866660004");
        // 同一个人紧接着再请求别的接口,仍然是脱敏值:明文开关只对当次请求有效
        assertThat(http.get(USERS + "/" + id).json().path("data").path("mobile").asText()).isEqualTo("138****0004");
        assertThat(http.get(USERS + "?keyword=dc_u4").body()).doesNotContain("13866660004");

        // 审计:谁、何时、看了谁;审计表里没有任何明文
        var audit = row("SELECT * FROM sys_audit_log WHERE tenant_id = 1 AND biz_type = 'user' AND biz_id = ? AND action = '查看敏感信息'", String.valueOf(id));
        assertThat(audit).containsEntry("username", "boss").containsEntry("result_code", 0).containsEntry("http_method", "GET");
        assertThat(count("""
                SELECT COUNT(*) FROM sys_audit_log
                 WHERE CONCAT_WS('|', changes, request_params, error_message, request_uri)
                       LIKE '%13866660004%' OR CONCAT_WS('|', changes, request_params, error_message, request_uri) LIKE '%dc.four@example.com%'
                """)).isZero();
    }

    @Test
    void withoutThePermissionTheSensitiveEndpointIsRefusedAndTheAttemptIsAudited() {
        long id = createUser(platform("boss"), "dc_u5", "dc.five@example.com", "13866660005");

        TestHttp.Response denied = platform("limited").get(USERS + "/" + id + "/sensitive");   // limited 没有 data:unmask

        assertThat(denied.status()).isEqualTo(403);
        assertThat(denied.body()).doesNotContain("13866660005").doesNotContain("dc.five");
        var audit = row("SELECT result_code FROM sys_audit_log WHERE tenant_id = 1 AND username = 'limited' AND biz_id = ? AND action = '查看敏感信息'",
                String.valueOf(id));
        assertThat(((Number) audit.get("result_code")).intValue()).isNotZero();
        assertThat(new TestHttp(port).get(USERS + "/" + id + "/sensitive").status()).isEqualTo(401);
        assertThat(loginAs("t10", "t10admin").get(USERS + "/" + id + "/sensitive").status()).as("其他租户").isEqualTo(403);
    }

    @Test
    void thePermissionDoesNotWidenWhichUsersCanBeSeen() {
        prepareUnmasker();
        long outOfScope = createUser(platform("boss"), "dc_u6", "dc.six@example.com", "13866660006");   // 甲部门,但 unmasker 只能看自己
        TestHttp http = loginAs("platform", "unmasker");
        long self = userId("unmasker", 1);

        assertThat(http.get(USERS + "/" + self + "/sensitive").status()).isEqualTo(200);
        TestHttp.Response other = http.get(USERS + "/" + outOfScope + "/sensitive");
        assertThat(other.status()).as("数据范围外表现为不存在").isEqualTo(404);
        assertThat(other.body()).doesNotContain("13866660006");
        assertThat(http.get(USERS + "/987654321/sensitive").status()).isEqualTo(404);
    }

    private void prepareUnmasker() {
        if (!FIXTURE.compareAndSet(false, true) || count("SELECT COUNT(*) FROM sys_user WHERE tenant_id = 1 AND username = 'unmasker'") > 0) {
            return;
        }
        // 只有"用户列表"与"查看明文"两个权限点,数据范围仅本人
        long role = role(1, "r_unmask", 4, 1000, 1001, 2000, 2001, 2102);
        insertUser("unmasker", 1, DEPT_A, role);
    }

    // ------------------------------------------------------------------ 敏感参数加密落库

    @Test
    void turningAConfigSensitiveEncryptsTheExistingPlaintextAndInternalReadsStillWork() {
        TestHttp http = platform("boss");
        long id = idOf(http.post(CONFIGS, body("configKey", "dc.turn.on", "configValue", "plain-until-now", "name", "转敏感")), "data.id");
        assertThat(row("SELECT config_value FROM sys_config WHERE id = ?", id).get("config_value")).isEqualTo("plain-until-now");

        TestHttp.Response r = http.put(CONFIGS + "/" + id, body("sensitive", 1));

        assertThat(r.status()).as(r.body()).isEqualTo(200);
        assertThat(r.json().path("data").path("configValue").asText()).isEqualTo("******");
        String stored = (String) row("SELECT config_value FROM sys_config WHERE id = ?", id).get("config_value");
        assertThat(stored).startsWith("enc:v1:t1:").doesNotContain("plain-until-now");
        assertThat(TenantContext.runAs(1L, () -> configService.getValue("dc.turn.on").orElseThrow())).isEqualTo("plain-until-now");
    }

    @Test
    void legacyPlaintextSensitiveRowsStayReadableUntilTheyAreSavedAgain() {
        long id = 8_700_001L;
        jdbc.update("INSERT INTO sys_config (id, tenant_id, config_key, config_value, name, `sensitive`) VALUES (?, 1, 'dc.legacy', 'legacy-plain', '存量', 1)", id);
        try {
            assertThat(TenantContext.runAs(1L, () -> configService.getValue("dc.legacy").orElseThrow())).isEqualTo("legacy-plain");

            assertThat(platform("boss").put(CONFIGS + "/" + id, body("configValue", "now-encrypted")).status()).isEqualTo(200);

            assertThat((String) row("SELECT config_value FROM sys_config WHERE id = ?", id).get("config_value")).startsWith("enc:v1:");
            assertThat(TenantContext.runAs(1L, () -> configService.getValue("dc.legacy").orElseThrow())).isEqualTo("now-encrypted");
        } finally {
            jdbc.update("DELETE FROM sys_config WHERE id = ?", id);
        }
    }

    @Test
    void theTestContextHasAnActiveKeyAndEncryptionRoundTrips() {
        assertThat(cipher.configured()).isTrue();
        assertThat(cipher.decrypt(cipher.encrypt("x"))).isEqualTo("x");
    }
}
