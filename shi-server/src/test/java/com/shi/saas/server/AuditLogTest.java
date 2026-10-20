package com.shi.saas.server;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static com.shi.saas.server.TestHttp.login;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 审计与字段级历史:谁在何时对什么做了什么、改了哪些字段、结果如何;敏感值不入库;表只追加;租户隔离。
 */
class AuditLogTest extends AdminTestBase {

    private static final String USERS = "/api/v1/system/users";
    private static final String ROLES = "/api/v1/system/roles";
    private static final String CONFIGS = "/api/v1/system/configs";
    private static final String OPERATE_LOGS = "/api/v1/audit/operate-logs";
    private static final String LOGIN_LOGS = "/api/v1/audit/login-logs";
    private static final String HISTORY = "/api/v1/audit/history";

    private static final AtomicBoolean TENANT_11_READY = new AtomicBoolean();
    private static final String MOBILE_0 = "13700000000";
    private static final String MOBILE_1 = "13800001111";
    private static final String MOBILE_2 = "13900002222";

    // ------------------------------------------------------------------ 记录内容

    @Test
    void creatingAUserLeavesARowWithActorTargetAndFieldChangesButNoSecrets() {
        TestHttp http = platform("boss");
        TestHttp.Response created = http.post(USERS, body("username", "audit_u1", "password", "Str0ng-Passw0rd-1",
                "nickname", "审计一", "deptId", DEPT_A, "email", "audit1@example.com", "mobile", MOBILE_1));
        assertThat(created.status()).as(created.body()).isEqualTo(200);
        long id = idOf(created, "data.id");

        Map<String, Object> row = single("SELECT * FROM sys_audit_log WHERE tenant_id = 1 AND biz_type = 'user' AND biz_id = ?", id);
        assertThat(row).containsEntry("module", "用户管理").containsEntry("action", "新增用户")
                .containsEntry("op_type", 1).containsEntry("result_code", 0)
                .containsEntry("username", "boss").containsEntry("http_method", "POST")
                .containsEntry("request_uri", USERS).containsEntry("actor_type", 1);
        assertThat(((Number) row.get("user_id")).longValue()).isEqualTo(boss);
        assertThat(row.get("trace_id")).isNotNull();
        assertThat(row.get("client_ip")).isNotNull();
        assertThat(((Number) row.get("duration_ms")).intValue()).isGreaterThanOrEqualTo(0);
        assertThat(row.get("created_at")).isNotNull();

        Map<String, JsonNode> changes = changesOf(row);
        assertThat(changes.get("username").path("new").asText()).isEqualTo("audit_u1");
        assertThat(changes.get("nickname").path("new").asText()).isEqualTo("审计一");
        assertThat(changes.get("roles")).as("未分配角色时没有角色变更").isNull();
        // 邮箱是 CONFIDENTIAL:只记脱敏值
        assertThat(changes.get("email").path("level").asText()).isEqualTo("CONFIDENTIAL");
        assertThat(changes.get("email").path("new").asText()).as("审计里的脱敏方式与接口一致").isEqualTo("a***@example.com");
        // 密码、手机号是 RESTRICTED:只记"已变更",没有任何值
        for (String field : List.of("password", "mobile")) {
            JsonNode change = changes.get(field);
            assertThat(change).as(field).isNotNull();
            assertThat(change.path("level").asText()).isEqualTo("RESTRICTED");
            assertThat(change.path("old").isNull()).isTrue();
            assertThat(change.path("new").isNull()).isTrue();
        }
        assertNoSecretStored("Str0ng-Passw0rd-1", MOBILE_1, "audit1@example.com", "$2a$", "{bcrypt}", "{argon2");
    }

    @Test
    void updatingAUserRecordsOnlyWhatChanged() {
        TestHttp http = platform("boss");
        long id = idOf(http.post(USERS, body("username", "audit_u2", "password", "Str0ng-Passw0rd-1",
                "nickname", "原昵称", "deptId", DEPT_A, "mobile", MOBILE_0)), "data.id");

        TestHttp.Response updated = http.put(USERS + "/" + id, body("nickname", "新昵称", "mobile", MOBILE_2, "remark", "r"));
        assertThat(updated.status()).as(updated.body()).isEqualTo(200);

        Map<String, Object> row = single("SELECT * FROM sys_audit_log WHERE tenant_id = 1 AND biz_id = ? AND action = '修改用户'", id);
        assertThat(row).containsEntry("op_type", 2).containsEntry("result_code", 0).containsEntry("http_method", "PUT");
        Map<String, JsonNode> changes = changesOf(row);
        assertThat(changes.keySet()).containsExactlyInAnyOrder("nickname", "mobile", "remark");
        assertThat(changes.get("nickname").path("old").asText()).isEqualTo("原昵称");
        assertThat(changes.get("nickname").path("new").asText()).isEqualTo("新昵称");
        assertThat(changes.get("nickname").path("label").asText()).isEqualTo("昵称");
        assertThat(changes.get("mobile").path("level").asText()).isEqualTo("RESTRICTED");
        assertThat(changes.get("remark").path("old").isNull()).isTrue();
        assertNoSecretStored(MOBILE_0, MOBILE_2);

        // 没有实际变化的更新不产生变更记录(行仍在,但 changes 为空)
        assertThat(http.put(USERS + "/" + id, body("nickname", "新昵称")).status()).isEqualTo(200);
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT changes FROM sys_audit_log WHERE tenant_id = 1 AND biz_id = ? AND action = '修改用户' ORDER BY id", id);
        assertThat(rows).hasSize(2);
        assertThat(rows.get(1).get("changes")).isNull();
    }

    @Test
    void deleteRecordsTheOldValuesAndResetPasswordNeverRecordsAnyPassword() {
        TestHttp http = platform("boss");
        long id = idOf(http.post(USERS, body("username", "audit_u3", "password", "Str0ng-Passw0rd-1",
                "nickname", "待重置", "deptId", DEPT_A)), "data.id");

        TestHttp.Response reset = http.post(USERS + "/" + id + "/reset-password", "{}");
        assertThat(reset.status()).as(reset.body()).isEqualTo(200);
        String generated = reset.json().path("data").path("generatedPassword").asText();
        assertThat(generated).isNotBlank();
        Map<String, Object> resetRow = single("SELECT * FROM sys_audit_log WHERE tenant_id = 1 AND biz_id = ? AND action = '重置密码'", id);
        assertThat(changesOf(resetRow).keySet()).containsExactly("password");
        assertThat(changesOf(resetRow).get("password").path("level").asText()).isEqualTo("RESTRICTED");
        assertNoSecretStored(generated);

        assertThat(http.delete(USERS + "/" + id).status()).isEqualTo(200);
        Map<String, Object> deleted = single("SELECT * FROM sys_audit_log WHERE tenant_id = 1 AND biz_id = ? AND action = '删除用户'", id);
        assertThat(deleted).containsEntry("op_type", 3).containsEntry("result_code", 0);
        Map<String, JsonNode> changes = changesOf(deleted);
        assertThat(changes.get("username").path("old").asText()).isEqualTo("audit_u3");
        assertThat(changes.get("username").path("new").isNull()).isTrue();
    }

    @Test
    void roleMenuAndRelationChangesAreRecordedAsSetDifferences() {
        TestHttp http = platform("boss");
        long id = idOf(http.post(ROLES, body("code", "audit_r1", "name", "审计角色")), "data.id");
        assertThat(http.put(ROLES + "/" + id + "/menus", body("menuIds", List.of(1001, 1101))).status()).isEqualTo(200);
        assertThat(http.put(ROLES + "/" + id + "/menus", body("menuIds", List.of(1101))).status()).isEqualTo(200);

        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM sys_audit_log WHERE tenant_id = 1 AND biz_type = 'role' AND biz_id = ? AND action = '分配菜单权限' ORDER BY id", String.valueOf(id));
        assertThat(rows).hasSize(2);
        JsonNode first = changesOf(rows.get(0)).get("menuIds");
        assertThat(first.path("old").asText()).isEmpty();
        assertThat(first.path("new").asText()).isEqualTo("1001,1101");
        JsonNode second = changesOf(rows.get(1)).get("menuIds");
        assertThat(second.path("old").asText()).isEqualTo("1001,1101");
        assertThat(second.path("new").asText()).isEqualTo("1101");

        // 创建时 bizId 来自返回值
        assertThat(count("SELECT COUNT(*) FROM sys_audit_log WHERE tenant_id = 1 AND biz_type = 'role' AND biz_id = ? AND action = '新增角色'",
                String.valueOf(id))).isEqualTo(1);
    }

    @Test
    void sensitiveConfigValuesNeverReachTheAuditTable() {
        TestHttp http = platform("boss");
        TestHttp.Response created = http.post(CONFIGS, body("configKey", "audit.secret", "configValue", "First-S3cret-Value",
                "name", "审计密钥", "sensitive", 1));
        assertThat(created.status()).as(created.body()).isEqualTo(200);
        long id = idOf(created, "data.id");
        assertThat(http.put(CONFIGS + "/" + id, body("configValue", "Second-S3cret-Value")).status()).isEqualTo(200);

        Map<String, Object> update = single("SELECT * FROM sys_audit_log WHERE tenant_id = 1 AND biz_id = ? AND action = '修改参数'", id);
        JsonNode value = changesOf(update).get("configValue");
        assertThat(value).isNotNull();
        assertThat(value.path("level").asText()).isEqualTo("RESTRICTED");
        assertNoSecretStored("S3cret-Value");

        // 非敏感参数的值正常记录
        long plain = idOf(http.post(CONFIGS, body("configKey", "audit.plain", "configValue", "v1", "name", "普通")), "data.id");
        assertThat(http.put(CONFIGS + "/" + plain, body("configValue", "v2")).status()).isEqualTo(200);
        Map<String, Object> plainUpdate = single("SELECT * FROM sys_audit_log WHERE tenant_id = 1 AND biz_id = ? AND action = '修改参数'", plain);
        assertThat(changesOf(plainUpdate).get("configValue").path("new").asText()).isEqualTo("v2");
    }

    // ------------------------------------------------------------------ 失败与拒绝也留痕

    @Test
    void deniedAndFailedCallsAreRecordedWithTheirResultAndNoChanges() {
        long victim = idOf(platform("boss").post(USERS, body("username", "audit_u4", "password", "Str0ng-Passw0rd-1",
                "nickname", "被攻击", "deptId", DEPT_B)), "data.id");

        // a1 没有任何角色:无权限的修改被拒绝,但留下一条失败记录
        TestHttp a1Http = loginAs("platform", "a1");
        TestHttp.Response denied = a1Http.put(USERS + "/" + victim, body("nickname", "hacked"));
        assertThat(denied.status()).isEqualTo(403);
        Map<String, Object> row = single("SELECT * FROM sys_audit_log WHERE tenant_id = 1 AND username = 'a1' AND biz_id = ?", victim);
        assertThat(row).containsEntry("module", "用户管理").containsEntry("action", "修改用户");
        assertThat(((Number) row.get("result_code")).intValue()).isEqualTo(denied.json().path("code").asInt()).isNotZero();
        assertThat(row.get("error_message")).isNotNull();
        assertThat(row.get("changes")).isNull();
        assertThat(jdbc.queryForObject("SELECT nickname FROM sys_user WHERE id = ?", String.class, victim)).isEqualTo("被攻击");

        // 业务失败(用户名重复)同样留痕,不带变更
        TestHttp bossHttp = platform("boss");
        TestHttp.Response duplicate = bossHttp.post(USERS, body("username", "audit_u4", "password", "Str0ng-Passw0rd-1",
                "nickname", "重复", "deptId", DEPT_B));
        assertThat(duplicate.status()).isGreaterThanOrEqualTo(400);
        List<Map<String, Object>> failures = jdbc.queryForList(
                "SELECT * FROM sys_audit_log WHERE tenant_id = 1 AND username = 'boss' AND action = '新增用户' AND result_code <> 0 AND request_uri = ?", USERS);
        assertThat(failures).isNotEmpty();
        assertThat(failures).allSatisfy(f -> assertThat(f.get("changes")).isNull());
    }

    @Test
    void requestParametersAreRecordedWithSensitiveNamesMasked() {
        TestHttp http = platform("boss");
        long id = idOf(http.post(USERS, body("username", "audit_u5", "password", "Str0ng-Passw0rd-1",
                "nickname", "参数", "deptId", DEPT_B)), "data.id");
        TestHttp.Response r = http.put(USERS + "/" + id + "/status?token=abc123&note=hello", body("status", 1));
        assertThat(r.status()).as(r.body()).isEqualTo(200);

        Map<String, Object> row = single("SELECT * FROM sys_audit_log WHERE tenant_id = 1 AND biz_id = ? AND action = '启用/停用用户'", id);
        JsonNode params = parse((String) row.get("request_params"));
        assertThat(params.path("token").asText()).isEqualTo("******");
        assertThat(params.path("note").asText()).isEqualTo("hello");
        assertThat(String.valueOf(row.get("request_params"))).doesNotContain("abc123");
        assertThat(changesOf(row).get("status").path("new").asInt()).isEqualTo(1);
    }

    // ------------------------------------------------------------------ 只追加

    @Test
    void auditAndLoginLogsAreAppendOnlyAtTheDatabaseLevel() {
        platform("boss").post(USERS, body("username", "audit_u6", "password", "Str0ng-Passw0rd-1", "nickname", "x", "deptId", DEPT_B));
        Long auditId = jdbc.queryForObject("SELECT MAX(id) FROM sys_audit_log", Long.class);
        Long loginId = jdbc.queryForObject("SELECT MAX(id) FROM sys_login_log", Long.class);
        assertThat(auditId).isNotNull();
        assertThat(loginId).isNotNull();

        assertThatThrownBy(() -> jdbc.update("UPDATE sys_audit_log SET module = 'x' WHERE id = ?", auditId)).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("DELETE FROM sys_audit_log WHERE id = ?", auditId)).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE sys_login_log SET username = 'x' WHERE id = ?", loginId)).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("DELETE FROM sys_login_log WHERE id = ?", loginId)).isInstanceOf(DataAccessException.class);
    }

    // ------------------------------------------------------------------ 查询接口

    @Test
    void operateLogsAreQueryableByFilterAndDetailAndRequirePermission() {
        TestHttp bossHttp = platform("boss");
        long id = idOf(bossHttp.post(USERS, body("username", "audit_u7", "password", "Str0ng-Passw0rd-1",
                "nickname", "查询", "deptId", DEPT_B)), "data.id");
        bossHttp.put(USERS + "/" + id, body("nickname", "查询2"));

        TestHttp.Response byBiz = bossHttp.get(OPERATE_LOGS + "?bizType=user&bizId=" + id);
        assertThat(byBiz.status()).as(byBiz.body()).isEqualTo(200);
        assertThat(texts(byBiz, "data.records", "action")).containsExactly("修改用户", "新增用户");   // 最新在前
        assertThat(byBiz.json().path("data").path("total").asInt()).isEqualTo(2);
        assertThat(byBiz.body()).doesNotContain("$2a$");

        TestHttp.Response filtered = bossHttp.get(OPERATE_LOGS + "?bizType=user&bizId=" + id + "&opType=1&username=bos&success=true");
        assertThat(texts(filtered, "data.records", "action")).containsExactly("新增用户");
        assertThat(bossHttp.get(OPERATE_LOGS + "?bizType=user&bizId=" + id + "&opType=3").json().path("data").path("total").asInt()).isZero();
        assertThat(bossHttp.get(OPERATE_LOGS + "?bizType=user&bizId=" + id + "&success=false").json().path("data").path("total").asInt()).isZero();

        // LIKE 通配符被转义:% 不会匹配全部
        assertThat(bossHttp.get(OPERATE_LOGS + "?username=%25").json().path("data").path("total").asInt()).isZero();

        // 时间范围
        Instant now = Instant.now();
        assertThat(bossHttp.get(OPERATE_LOGS + "?bizType=user&bizId=" + id + "&from=" + now.minus(1, ChronoUnit.HOURS))
                .json().path("data").path("total").asInt()).isEqualTo(2);
        assertThat(bossHttp.get(OPERATE_LOGS + "?bizType=user&bizId=" + id + "&from=" + now.plus(1, ChronoUnit.HOURS))
                .json().path("data").path("total").asInt()).isZero();
        assertThat(bossHttp.get(OPERATE_LOGS + "?bizType=user&bizId=" + id + "&to=" + now.minus(1, ChronoUnit.HOURS))
                .json().path("data").path("total").asInt()).isZero();

        // 详情带字段变更
        long logId = byBiz.json().path("data").path("records").get(0).path("id").asLong();
        TestHttp.Response detail = bossHttp.get(OPERATE_LOGS + "/" + logId);
        assertThat(detail.json().path("data").path("changes").get(0).path("field").asText()).isEqualTo("nickname");
        assertThat(bossHttp.get(OPERATE_LOGS + "/1").status()).isEqualTo(404);

        // 参数校验
        assertThat(bossHttp.get(OPERATE_LOGS + "?size=500").status()).isEqualTo(400);
        assertThat(bossHttp.get(OPERATE_LOGS + "?opType=9").status()).isEqualTo(400);

        // 没有审计权限:403;未登录:401
        TestHttp limitedHttp = platform("limited");
        assertThat(limitedHttp.get(OPERATE_LOGS).status()).isEqualTo(403);
        assertThat(limitedHttp.get(OPERATE_LOGS + "/" + logId).status()).isEqualTo(403);
        assertThat(limitedHttp.get(HISTORY + "?bizType=user&bizId=" + id).status()).isEqualTo(403);
        assertThat(limitedHttp.get(LOGIN_LOGS).status()).isEqualTo(403);
        assertThat(new TestHttp(port).get(OPERATE_LOGS).status()).isEqualTo(401);
    }

    @Test
    void historyShowsOnlySuccessfulChangesOfThatObjectNewestFirst() {
        TestHttp bossHttp = platform("boss");
        long id = idOf(bossHttp.post(USERS, body("username", "audit_u8", "password", "Str0ng-Passw0rd-1",
                "nickname", "历史", "deptId", DEPT_B)), "data.id");
        bossHttp.put(USERS + "/" + id, body("nickname", "历史2"));
        loginAs("platform", "a1").put(USERS + "/" + id, body("nickname", "hack"));       // 被拒绝,不应出现在历史里
        bossHttp.put(USERS + "/" + id, body("nickname", "历史3"));

        TestHttp.Response history = bossHttp.get(HISTORY + "?bizType=user&bizId=" + id);
        assertThat(history.status()).as(history.body()).isEqualTo(200);
        assertThat(texts(history, "data.records", "action")).containsExactly("修改用户", "修改用户", "新增用户");
        assertThat(history.json().path("data").path("records").get(0).path("changes").get(0).path("new").asText()).isEqualTo("历史3");
        assertThat(history.body()).doesNotContain("hack");

        assertThat(bossHttp.get(HISTORY + "?bizType=user").status()).isEqualTo(400);
        assertThat(bossHttp.get(HISTORY + "?bizType=user&bizId=0").json().path("data").path("total").asInt()).isZero();
    }

    @Test
    void loginLogsRecordSuccessAndFailureAndAreFilterable() {
        platform("boss");
        TestHttp ghost = new TestHttp(port);
        ghost.fetchCsrf();
        assertThat(ghost.post("/api/v1/auth/login", login("platform", "ghost_audit", "Wrong-Passw0rd-1")).status()).isEqualTo(401);

        TestHttp bossHttp = platform("boss");
        TestHttp.Response ok = bossHttp.get(LOGIN_LOGS + "?username=boss&success=true");
        assertThat(ok.status()).as(ok.body()).isEqualTo(200);
        assertThat(ok.json().path("data").path("total").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(texts(ok, "data.records", "username")).allMatch(u -> u.contains("boss"));
        assertThat(ok.json().path("data").path("records").findValuesAsText("success")).allMatch("true"::equals);

        TestHttp.Response failed = bossHttp.get(LOGIN_LOGS + "?username=ghost_audit&success=false");
        assertThat(failed.json().path("data").path("total").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(failed.json().path("data").path("records").get(0).path("failReason").asText()).isNotBlank();
        assertThat(bossHttp.get(LOGIN_LOGS + "?username=ghost_audit&success=true").json().path("data").path("total").asInt()).isZero();
        assertThat(bossHttp.get(LOGIN_LOGS + "?size=500").status()).isEqualTo(400);
        assertThat(failed.body()).doesNotContain("Wrong-Passw0rd-1");
    }

    // ------------------------------------------------------------------ 租户隔离

    @Test
    void tenantsOnlySeeTheirOwnAuditAndLoginLogs() {
        prepareTenant11();
        // 平台租户产生记录
        long platformUser = idOf(platform("boss").post(USERS, body("username", "audit_u9", "password", "Str0ng-Passw0rd-1",
                "nickname", "隔离", "deptId", DEPT_B)), "data.id");
        long platformLog = jdbc.queryForObject(
                "SELECT id FROM sys_audit_log WHERE tenant_id = 1 AND biz_id = ? AND action = '新增用户'", Long.class, String.valueOf(platformUser));

        TestHttp t11 = loginAs("t11", "t11audit");
        TestHttp.Response operate = t11.get(OPERATE_LOGS + "?size=200");
        assertThat(operate.status()).as(operate.body()).isEqualTo(200);
        assertThat(texts(operate, "data.records", "username")).doesNotContain("boss", "limited", "a1");
        assertThat(operate.body()).doesNotContain("audit_u9");
        assertThat(t11.get(OPERATE_LOGS + "/" + platformLog).status()).as("别的租户的记录表现为不存在").isEqualTo(404);
        assertThat(t11.get(HISTORY + "?bizType=user&bizId=" + platformUser).json().path("data").path("total").asInt()).isZero();

        TestHttp.Response logins = t11.get(LOGIN_LOGS + "?size=200");
        assertThat(logins.status()).isEqualTo(200);
        assertThat(texts(logins, "data.records", "username")).isNotEmpty().containsOnly("t11audit");

        // 本租户自己的操作会记在本租户下
        assertThat(t11.post(ROLES, body("code", "t11_extra", "name", "t11角色")).status()).isEqualTo(403);   // 套餐里没有角色权限
        assertThat(count("SELECT COUNT(*) FROM sys_audit_log WHERE tenant_id = 11 AND username = 't11audit'")).isGreaterThanOrEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM sys_audit_log WHERE tenant_id = 1 AND username = 't11audit'")).isZero();
    }

    // ------------------------------------------------------------------ 夹具

    /** 租户 11:只有审计中心的权限(操作日志、登录日志、变更历史)。 */
    private void prepareTenant11() {
        if (!TENANT_11_READY.compareAndSet(false, true)) {
            return;
        }
        if (count("SELECT COUNT(*) FROM sys_tenant WHERE id = 11") > 0) {
            return;
        }
        long[] menus = {2000, 2001, 2002, 2101};
        jdbc.update("INSERT INTO sys_tenant_package (id, name) VALUES (901, 'pkg-audit')");
        for (long menu : menus) {
            jdbc.update("INSERT INTO sys_package_menu (package_id, menu_id) VALUES (901, ?)", menu);
        }
        jdbc.update("INSERT INTO sys_tenant (id, code, name, package_id) VALUES (11, 't11', 'T11', 901)");
        dept(8301, 11, 0, ",", "t11-root");
        long role = role(11, "t11_audit", 1, menus);
        insertUser("t11audit", 11, 8301, role);
    }

    // ------------------------------------------------------------------ 工具

    private Map<String, Object> single(String sql, Object... args) {
        List<Map<String, Object>> rows = jdbc.queryForList(sql, args);
        assertThat(rows).as(sql + " " + List.of(args)).hasSize(1);
        return rows.get(0);
    }

    private Map<String, JsonNode> changesOf(Map<String, Object> row) {
        Object raw = row.get("changes");
        assertThat(raw).as("changes 不应为空").isNotNull();
        Map<String, JsonNode> result = new java.util.LinkedHashMap<>();
        parse(raw.toString()).forEach(node -> result.put(node.path("field").asText(), node));
        return result;
    }

    private static JsonNode parse(String json) {
        try {
            return JSON.readTree(json);
        } catch (Exception e) {
            throw new IllegalStateException(json, e);
        }
    }

    /** 审计表的任何文本列里都不能出现这些值(密码、手机号、哈希前缀、敏感参数值等)。 */
    private void assertNoSecretStored(String... secrets) {
        for (String secret : secrets) {
            int hits = count("""
                    SELECT COUNT(*) FROM sys_audit_log
                     WHERE CONCAT_WS('|', changes, request_params, error_message, request_uri, biz_id) LIKE CONCAT('%', ?, '%')
                    """, secret);
            assertThat(hits).as("审计表中不应出现 %s", secret).isZero();
        }
    }
}
