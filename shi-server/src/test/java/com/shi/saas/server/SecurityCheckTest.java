package com.shi.saas.server;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 安全体检接口:权限、报告结构、秘密不外泄、系统模块的查库检查项。 */
class SecurityCheckTest extends AdminTestBase {

    private static final String URL = "/api/v1/system/security-check";

    private static JsonNode item(JsonNode report, String id) {
        for (JsonNode item : report.path("data").path("items")) {
            if (id.equals(item.path("id").asText())) {
                return item;
            }
        }
        throw new AssertionError("报告里没有体检项 " + id + ": " + report);
    }

    @Test
    void reportContainsAllBuiltInAndSystemChecksWithConsistentSummary() {
        TestHttp.Response r = platform("boss").get(URL);

        assertThat(r.status()).as(r.body()).isEqualTo(200);
        JsonNode data = r.json().path("data");
        List<String> ids = new ArrayList<>();
        data.path("items").forEach(i -> ids.add(i.path("id").asText()));
        assertThat(ids).contains("https", "session-cookie", "password-policy", "login-protection", "session-limits",
                "security-headers", "api-docs", "actuator", "data-encryption-key", "database-account", "redis-auth",
                "flyway-state", "pending-password-change", "plaintext-sensitive-configs").doesNotHaveDuplicates();

        JsonNode summary = data.path("summary");
        int total = summary.path("total").asInt();
        assertThat(total).isEqualTo(ids.size());
        assertThat(summary.path("passed").asInt() + summary.path("warned").asInt() + summary.path("failed").asInt()).isEqualTo(total);
        assertThat(data.path("ranAt").asText()).isNotBlank();
        assertThat(data.path("production").isBoolean()).isTrue();
        data.path("items").forEach(i -> {
            assertThat(i.path("title").asText()).isNotBlank();
            assertThat(i.path("severity").asText()).isIn("LOW", "MEDIUM", "HIGH", "CRITICAL");
            assertThat(i.path("status").asText()).isIn("PASS", "WARN", "FAIL");
            assertThat(i.path("message").asText()).isNotBlank();
            if (!"PASS".equals(i.path("status").asText())) {
                assertThat(i.path("advice").asText()).as("%s 需要整改建议", i.path("id").asText()).isNotBlank();
            }
        });
    }

    @Test
    void itReflectsTheRealConfigurationOfThisContext() {
        JsonNode report = platform("boss").get(URL).json();

        // 测试上下文把登录限流放到了 100000:体检必须发现
        assertThat(item(report, "login-protection").path("status").asText()).isEqualTo("WARN");
        // 测试上下文配置了数据加密密钥
        assertThat(item(report, "data-encryption-key").path("status").asText()).isEqualTo("PASS");
        assertThat(item(report, "data-encryption-key").path("message").asText()).contains("t1");
        // 迁移都已执行
        assertThat(item(report, "flyway-state").path("status").asText()).isEqualTo("PASS");
        // 框架默认的 CSP 合格
        assertThat(item(report, "security-headers").path("status").asText()).isEqualTo("PASS");
        // 报告里失败项排在最前
        String firstStatus = report.path("data").path("items").get(0).path("status").asText();
        int lastFail = -1;
        int firstPass = Integer.MAX_VALUE;
        JsonNode items = report.path("data").path("items");
        for (int i = 0; i < items.size(); i++) {
            String status = items.get(i).path("status").asText();
            if ("FAIL".equals(status)) {
                lastFail = i;
            }
            if ("PASS".equals(status)) {
                firstPass = Math.min(firstPass, i);
            }
        }
        assertThat(lastFail).isLessThan(firstPass);
        assertThat(firstStatus).isIn("FAIL", "WARN", "PASS");
    }

    @Test
    void theReportNeverContainsSecrets() {
        String body = platform("boss").get(URL).body();

        assertThat(body).doesNotContain(TEST_DATA_KEY)
                .doesNotContain("InitAdmin-2026a")
                .doesNotContain(PASSWORD)
                .doesNotContain("jdbc:mysql")
                .doesNotContain("password=");
        String dbPassword = System.getenv("SHI_IT_MYSQL_ADMIN_PASSWORD");
        if (dbPassword != null && dbPassword.length() >= 4) {
            assertThat(body).doesNotContain(dbPassword);
        }
    }

    @Test
    void onlyHoldersOfThePermissionCanRunItAndEveryRunIsAudited() {
        assertThat(new TestHttp(port).get(URL).status()).isEqualTo(401);
        assertThat(platform("limited").get(URL).status()).isEqualTo(403);
        assertThat(loginAs("t10", "t10admin").get(URL).status()).as("套餐里没有安全体检").isEqualTo(403);

        assertThat(platform("boss").get(URL).status()).isEqualTo(200);
        assertThat(count("SELECT COUNT(*) FROM sys_audit_log WHERE tenant_id = 1 AND username = 'boss' AND module = '安全体检' AND result_code = 0"))
                .isGreaterThanOrEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM sys_audit_log WHERE tenant_id = 1 AND username = 'limited' AND module = '安全体检' AND result_code <> 0"))
                .isGreaterThanOrEqualTo(1);
    }

    @Test
    void staleFirstLoginPasswordsAreDetectedAndClearedOnceChanged() {
        long id = insertUser("sc_stale", 1, DEPT_A);
        try {
            jdbc.update("UPDATE sys_user SET must_change_password = 1, password_changed_at = DATE_SUB(UTC_TIMESTAMP(), INTERVAL 3 DAY) WHERE id = ?", id);
            JsonNode stale = item(platform("boss").get(URL).json(), "pending-password-change");
            assertThat(stale.path("status").asText()).isEqualTo("FAIL");
            assertThat(stale.path("message").asText()).contains("24");

            // 刚创建的(24 小时内)不算
            jdbc.update("UPDATE sys_user SET password_changed_at = UTC_TIMESTAMP() WHERE id = ?", id);
            assertThat(item(platform("boss").get(URL).json(), "pending-password-change").path("status").asText()).isEqualTo("PASS");

            // 停用的账号不算
            jdbc.update("UPDATE sys_user SET password_changed_at = DATE_SUB(UTC_TIMESTAMP(), INTERVAL 3 DAY), status = 1 WHERE id = ?", id);
            assertThat(item(platform("boss").get(URL).json(), "pending-password-change").path("status").asText()).isEqualTo("PASS");
        } finally {
            jdbc.update("DELETE FROM sys_user WHERE id = ?", id);
        }
    }

    @Test
    void plaintextSensitiveConfigsAreFlaggedAndClearedOnceEncrypted() {
        long id = 8_700_101L;
        jdbc.update("INSERT INTO sys_config (id, tenant_id, config_key, config_value, name, `sensitive`) VALUES (?, 1, 'sc.plain', 'visible-secret', '明文敏感参数', 1)", id);
        try {
            JsonNode flagged = item(platform("boss").get(URL).json(), "plaintext-sensitive-configs");
            assertThat(flagged.path("status").asText()).isEqualTo("FAIL");
            assertThat(flagged.path("advice").asText()).contains("重新保存");
            assertThat(platform("boss").get(URL).body()).doesNotContain("visible-secret");

            assertThat(platform("boss").put("/api/v1/system/configs/" + id, body("configValue", "now-encrypted")).status()).isEqualTo(200);

            assertThat(item(platform("boss").get(URL).json(), "plaintext-sensitive-configs").path("status").asText()).isEqualTo("PASS");
        } finally {
            jdbc.update("DELETE FROM sys_config WHERE id = ?", id);
        }
    }
}
