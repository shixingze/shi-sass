package com.shi.saas.server;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 个人资料:只作用于当前会话对应的账号,不需要用户管理权限;
 * 邮箱/手机号脱敏回显、原样提交不覆盖、昵称变化后会话里的主体同步更新;头像走同一套存储与租户隔离。
 */
class ProfileTest extends AdminTestBase {

    private static final String PROFILE = "/api/v1/auth/profile";
    private static final String AVATAR = "/api/v1/auth/avatar";
    private static final byte[] PNG = {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D};

    @Test
    void avatarCanBeUploadedReplacedAndRemoved() {
        TestHttp http = platform("boss");
        assertThat(http.get(AVATAR).status()).as("未设置头像时 404").isEqualTo(404);

        int auditsBefore = count("SELECT COUNT(*) FROM sys_audit_log WHERE tenant_id = 1 "
                + "AND module = '账号' AND action = '修改头像'");
        TestHttp.Response uploaded = http.upload(AVATAR, Map.of(), "avatar.png", "image/png", PNG);
        assertThat(uploaded.status()).as(uploaded.body()).isEqualTo(200);
        String avatarId = uploaded.json().path("data").path("avatar").asText();
        assertThat(avatarId).isNotBlank();
        assertThat(http.get("/api/v1/auth/me").json().path("data").path("avatar").asText())
                .as("/auth/me 带上头像文件 ID,前端据此拼地址").isEqualTo(avatarId);
        assertThat(count("SELECT COUNT(*) FROM sys_audit_log WHERE tenant_id = 1 "
                + "AND module = '账号' AND action = '修改头像'")).isEqualTo(auditsBefore + 1);

        TestHttp.Response image = http.get(AVATAR);
        assertThat(image.status()).isEqualTo(200);
        assertThat(image.header("content-type").orElse("")).startsWith("image/png");
        assertThat(image.header("x-content-type-options").orElse("")).isEqualTo("nosniff");

        assertThat(http.upload(AVATAR, Map.of(), "a.pdf", "application/pdf",
                "%PDF-1.7".getBytes(StandardCharsets.US_ASCII)).status()).as("只允许位图").isEqualTo(415);
        assertThat(http.upload(AVATAR, Map.of(), "fake.png", "image/png",
                "%PDF-1.7".getBytes(StandardCharsets.US_ASCII)).status()).as("扩展名与内容不符").isEqualTo(415);
        assertThat(http.upload(AVATAR, Map.of(), "big.png", "image/png", new byte[2 * 1024 * 1024 + 1]).status())
                .as("头像上限 2MB").isEqualTo(413);

        assertThat(http.delete(AVATAR).status()).isEqualTo(200);
        assertThat(http.get(AVATAR).status()).as("移除后不可再读").isEqualTo(404);
        assertThat(http.get("/api/v1/auth/me").json().path("data").path("avatar").asText(""))
                .as("移除后 /auth/me 不再返回头像").isEmpty();
    }

    @Test
    void profileIsSelfOnlyAndNicknameChangeRefreshesTheSession() {
        TestHttp bossHttp = platform("boss");

        TestHttp.Response profile = bossHttp.get(PROFILE);
        assertThat(profile.status()).as(profile.body()).isEqualTo(200);
        JsonNode data = profile.json().path("data");
        assertThat(data.path("userId").asText()).isEqualTo(String.valueOf(boss));
        assertThat(data.path("username").asText()).isEqualTo("boss");
        assertThat(data.path("tenantName").asText()).isEqualTo("平台");
        assertThat(data.path("deptName").asText()).isEqualTo("平台总部");
        assertThat(data.path("lastLoginAt").isNull()).as("登录后应有最近登录时间").isFalse();

        int auditsBefore = profileUpdates();
        TestHttp.Response updated = bossHttp.put(PROFILE, body("nickname", "平台管理员"));
        assertThat(updated.status()).as(updated.body()).isEqualTo(200);
        assertThat(updated.json().path("data").path("nickname").asText()).isEqualTo("平台管理员");

        assertThat(bossHttp.get("/api/v1/auth/me").json().path("data").path("nickname").asText())
                .as("会话里的昵称随资料更新,不需要重新登录").isEqualTo("平台管理员");
        assertThat(jdbc.queryForObject("SELECT nickname FROM sys_user WHERE id = ?", String.class, boss))
                .isEqualTo("平台管理员");
        assertThat(profileUpdates()).as("资料修改写审计").isEqualTo(auditsBefore + 1);
    }

    @Test
    void maskedEchoIsNotWrittenBackButRealChangesAre() {
        jdbc.update("UPDATE sys_user SET email = ?, mobile = ? WHERE id = ?",
                "boss@example.com", "13800138000", boss);

        TestHttp bossHttp = platform("boss");
        JsonNode data = bossHttp.get(PROFILE).json().path("data");
        String maskedEmail = data.path("email").asText();
        String maskedMobile = data.path("mobile").asText();
        assertThat(maskedEmail).isEqualTo("b***@example.com");
        assertThat(maskedMobile).isEqualTo("138****8000");

        // 前端的回显值原样提交:视为"不修改"
        TestHttp.Response echo = bossHttp.put(PROFILE,
                body("nickname", "boss", "email", maskedEmail, "mobile", maskedMobile));
        assertThat(echo.status()).as(echo.body()).isEqualTo(200);
        Map<String, Object> unchanged = row("SELECT email, mobile FROM sys_user WHERE id = ?", boss);
        assertThat(unchanged.get("email")).isEqualTo("boss@example.com");
        assertThat(unchanged.get("mobile")).isEqualTo("13800138000");

        // 真正修改 + 清空邮箱
        TestHttp.Response changed = bossHttp.put(PROFILE,
                body("nickname", "boss", "email", "", "mobile", "13900139000"));
        assertThat(changed.status()).as(changed.body()).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT email FROM sys_user WHERE id = ?", String.class, boss)).isNull();
        assertThat(jdbc.queryForObject("SELECT mobile FROM sys_user WHERE id = ?", String.class, boss))
                .isEqualTo("13900139000");

        assertThat(bossHttp.put(PROFILE, body("mobile", "not-a-phone")).status()).as("手机号格式").isEqualTo(400);
        assertThat(bossHttp.put(PROFILE, body("email", "not-an-email")).status()).as("邮箱格式").isEqualTo(400);
        assertThat(bossHttp.put(PROFILE, body("nickname", "   ")).status()).as("昵称不能为空").isEqualTo(400);
    }

    @Test
    void everyLoggedInUserCanEditOwnProfileButAnonymousCannot() {
        TestHttp nobody = platform("a1");
        assertThat(nobody.get(PROFILE).status()).as("没有用户管理权限也能看自己的资料").isEqualTo(200);
        assertThat(nobody.put(PROFILE, body("nickname", "a1")).status()).as("也能改自己的昵称").isEqualTo(200);

        TestHttp anonymous = new TestHttp(port);
        anonymous.fetchCsrf();
        assertThat(anonymous.get(PROFILE).status()).isEqualTo(401);
        assertThat(anonymous.put(PROFILE, body("nickname", "x")).status()).isEqualTo(401);
    }

    /** 当前账号的"修改个人资料"审计条数。 */
    private int profileUpdates() {
        return count("SELECT COUNT(*) FROM sys_audit_log WHERE tenant_id = 1 AND module = '账号' "
                + "AND biz_type = 'user' AND biz_id = ? AND op_type = 2", String.valueOf(boss));
    }
}
