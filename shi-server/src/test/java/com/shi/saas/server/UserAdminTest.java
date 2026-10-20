package com.shi.saas.server;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** 用户管理:增删改查、启停、重置密码、强制下线、数据范围、防越权、自我保护。 */
class UserAdminTest extends AdminTestBase {

    private static final String USERS = "/api/v1/system/users";

    private String newUser(String username, long dept) {
        return body("username", username, "password", PASSWORD, "nickname", username, "deptId", dept);
    }

    // ------------------------------------------------------------------ 新增

    @Test
    void createHashesThePasswordForcesAChangeAndIgnoresClientSuppliedInternalFields() {
        TestHttp bossHttp = platform("boss");
        TestHttp.Response r = bossHttp.post(USERS, body("username", "new1", "password", PASSWORD, "nickname", "New One",
                "deptId", DEPT_A, "email", "new1@example.com", "mobile", "13800000001",
                // 客户端企图指定的内部字段,必须被忽略
                "id", 1, "tenantId", 999, "status", 1, "mustChangePassword", 0, "deleted", 5, "createdBy", 42));
        assertThat(r.status()).as(r.body()).isEqualTo(200);
        assertThat(r.json().path("data").path("status").asInt()).isZero();
        assertThat(r.json().path("data").path("mustChangePassword").asBoolean()).isTrue();
        assertThat(r.body()).as("创建响应里的联系方式也是脱敏的").doesNotContain("new1@example.com").doesNotContain("13800000001");
        assertThat(r.body()).as("响应里不能出现密码或哈希").doesNotContain("{bcrypt}").doesNotContain("\"password\"");

        long id = idOf(r, "data.id");
        assertThat(id).isNotEqualTo(1L);
        var row = row("SELECT tenant_id, password, status, must_change_password, deleted, created_by FROM sys_user WHERE id = ?", id);
        assertThat(((Number) row.get("tenant_id")).longValue()).isEqualTo(1L);
        assertThat((String) row.get("password")).startsWith("{bcrypt}").doesNotContain(PASSWORD);
        assertThat(((Number) row.get("status")).intValue()).isZero();
        assertThat(((Number) row.get("must_change_password")).intValue()).isEqualTo(1);
        assertThat(((Number) row.get("deleted")).longValue()).isZero();
        assertThat(((Number) row.get("created_by")).longValue()).as("创建人取自登录主体").isEqualTo(boss);
    }

    @Test
    void createRejectsDuplicatesWeakPasswordsBadInputAndUnknownReferences() {
        TestHttp bossHttp = platform("boss");
        assertThat(bossHttp.post(USERS, newUser("dup1", DEPT_A)).status()).isEqualTo(200);

        TestHttp.Response sameNameDifferentCase = bossHttp.post(USERS, newUser("DUP1", DEPT_A));
        assertThat(sameNameDifferentCase.status()).isEqualTo(409);
        assertThat(sameNameDifferentCase.code()).isEqualTo(1002);

        TestHttp.Response weak = bossHttp.post(USERS, body("username", "weak1", "password", "short1", "nickname", "x", "deptId", DEPT_A));
        assertThat(weak.status()).isEqualTo(400);
        assertThat(weak.code()).isEqualTo(2007);

        assertThat(bossHttp.post(USERS, body("username", "a b", "password", PASSWORD, "nickname", "x", "deptId", DEPT_A)).code())
                .as("登录名含空格").isEqualTo(1000);
        assertThat(bossHttp.post(USERS, body("username", "nodept", "password", PASSWORD, "nickname", "x", "deptId", 987654321L)).status())
                .as("部门不存在").isEqualTo(404);
        assertThat(bossHttp.post(USERS, body("username", "norole", "password", PASSWORD, "nickname", "x", "deptId", DEPT_A,
                "roleIds", List.of(987654321L))).status()).as("角色不存在").isEqualTo(400);
        assertThat(count("SELECT COUNT(*) FROM sys_user WHERE username IN ('weak1','nodept','norole')"))
                .as("失败的请求不能留下数据").isZero();
    }

    @Test
    void createWithRolesAssignsThem() {
        TestHttp bossHttp = platform("boss");
        TestHttp.Response r = bossHttp.post(USERS, body("username", "withrole", "password", PASSWORD, "nickname", "x",
                "deptId", DEPT_A, "roleIds", List.of(limitedRole)));
        assertThat(r.status()).as(r.body()).isEqualTo(200);
        assertThat(texts(r, "data.roles", "code")).containsExactly("r_limited");
        assertThat(count("SELECT COUNT(*) FROM sys_user_role WHERE user_id = ? AND role_id = ?", idOf(r, "data.id"), limitedRole)).isEqualTo(1);
    }

    // ------------------------------------------------------------------ 查询

    @Test
    void listIsPagedFilteredAndEscapesWildcardsAndNeverReturnsPasswords() {
        TestHttp bossHttp = platform("boss");
        for (int i = 1; i <= 5; i++) {
            assertThat(bossHttp.post(USERS, newUser("pg_user_" + i, DEPT_B)).status()).isEqualTo(200);
        }

        TestHttp.Response first = bossHttp.get(USERS + "?keyword=pg_user&page=1&size=2");
        assertThat(first.status()).isEqualTo(200);
        assertThat(first.json().path("data").path("total").asInt()).isEqualTo(5);
        assertThat(first.json().path("data").path("records")).hasSize(2);
        assertThat(bossHttp.get(USERS + "?keyword=pg_user&page=3&size=2").json().path("data").path("records")).hasSize(1);

        // 通配符被当成普通字符:"p_user" 不能匹配 "pg_user_1";"%" 不能匹配全部
        assertThat(bossHttp.get(USERS + "?keyword=p_user").json().path("data").path("total").asInt()).isZero();
        assertThat(bossHttp.get(USERS + "?keyword=%25").json().path("data").path("total").asInt()).isZero();

        assertThat(first.body()).doesNotContain("password").doesNotContain("{bcrypt}");
        assertThat(bossHttp.get(USERS + "?size=0").status()).as("size 越界").isEqualTo(400);
        assertThat(bossHttp.get(USERS + "?size=1000").status()).isEqualTo(400);
    }

    @Test
    void deptFilterIncludesSubDepartmentsAndStatusFilterWorks() {
        TestHttp bossHttp = platform("boss");
        TestHttp.Response r = bossHttp.get(USERS + "?deptId=" + DEPT_A + "&size=200");
        assertThat(ids(r, "data.records")).contains(a1, a3, limited, peer).doesNotContain(b1, boss);

        long disabled = insertUser("filter_off", 1, DEPT_B);
        jdbc.update("UPDATE sys_user SET status = 1 WHERE id = ?", disabled);
        assertThat(ids(bossHttp.get(USERS + "?status=1&size=200"), "data.records")).contains(disabled).doesNotContain(b1);
    }

    @Test
    void getReturnsTheUserWithRolesAndUnknownIdIs404() {
        TestHttp bossHttp = platform("boss");
        TestHttp.Response r = bossHttp.get(USERS + "/" + peer);
        assertThat(r.status()).isEqualTo(200);
        assertThat(texts(r, "data.roles", "code")).containsExactly("tenant_admin");
        assertThat(bossHttp.get(USERS + "/987654321").status()).isEqualTo(404);
    }

    // ------------------------------------------------------------------ 修改 / 删除

    @Test
    void updateOnlyTouchesProvidedFieldsBumpsTheVersionAndCanClearOptionalFields() {
        TestHttp bossHttp = platform("boss");
        long id = idOf(bossHttp.post(USERS, body("username", "upd1", "password", PASSWORD, "nickname", "Before",
                "deptId", DEPT_A, "email", "upd1@example.com", "mobile", "13800000002")), "data.id");

        TestHttp.Response renamed = bossHttp.put(USERS + "/" + id, body("nickname", "After"));
        assertThat(renamed.status()).isEqualTo(200);
        assertThat(renamed.json().path("data").path("nickname").asText()).isEqualTo("After");
        assertThat(renamed.json().path("data").path("email").asText()).as("响应里的邮箱是脱敏值").isEqualTo("u***@example.com");
        assertThat(renamed.json().path("data").path("mobile").asText()).isEqualTo("138****0002");
        assertThat(row("SELECT email, mobile FROM sys_user WHERE id = ?", id)).as("未提供的字段保持不变,库里是原值")
                .containsEntry("email", "upd1@example.com").containsEntry("mobile", "13800000002");
        assertThat(count("SELECT version FROM sys_user WHERE id = ?", id)).isEqualTo(1);
        assertThat(((Number) row("SELECT updated_by FROM sys_user WHERE id = ?", id).get("updated_by")).longValue()).isEqualTo(boss);

        TestHttp.Response cleared = bossHttp.put(USERS + "/" + id, body("email", "", "mobile", ""));
        assertThat(cleared.status()).as(cleared.body()).isEqualTo(200);
        var row = row("SELECT email, mobile, nickname FROM sys_user WHERE id = ?", id);
        assertThat(row.get("email")).isNull();
        assertThat(row.get("mobile")).isNull();
        assertThat(row.get("nickname")).isEqualTo("After");

        assertThat(bossHttp.put(USERS + "/" + id, body("deptId", 987654321L)).status()).as("部门不存在").isEqualTo(404);
        assertThat(bossHttp.put(USERS + "/" + id, body("email", "not-an-email")).status()).isEqualTo(400);
        assertThat(bossHttp.put(USERS + "/" + id, body("username", "renamed")).status()).as("登录名不可修改,字段被忽略").isEqualTo(200);
        assertThat(row("SELECT username FROM sys_user WHERE id = ?", id).get("username")).isEqualTo("upd1");
    }

    @Test
    void deleteIsLogicalFreesTheUsernameRemovesRolesAndKillsSessions() {
        TestHttp bossHttp = platform("boss");
        long id = idOf(bossHttp.post(USERS, body("username", "del1", "password", PASSWORD, "nickname", "x", "deptId", DEPT_A,
                "roleIds", List.of(limitedRole))), "data.id");
        TestHttp session = loginAs("platform", "del1");
        assertThat(session.get("/api/v1/auth/me").status()).isEqualTo(200);

        assertThat(bossHttp.delete(USERS + "/" + id).status()).isEqualTo(200);

        assertThat(((Number) row("SELECT deleted FROM sys_user WHERE id = ?", id).get("deleted")).longValue()).isEqualTo(id);
        assertThat(count("SELECT COUNT(*) FROM sys_user_role WHERE user_id = ?", id)).isZero();
        assertThat(session.get("/api/v1/auth/me").status()).as("删除后在线会话立即失效").isEqualTo(401);
        assertThat(bossHttp.get(USERS + "/" + id).status()).isEqualTo(404);
        assertThat(bossHttp.post(USERS, body("username", "del1", "password", PASSWORD, "nickname", "x", "deptId", DEPT_A)).status())
                .as("逻辑删除后可重建同名账号").isEqualTo(200);
    }

    // ------------------------------------------------------------------ 状态 / 密码 / 会话

    @Test
    void disablingKicksSessionsAndBlocksLoginUntilReEnabled() {
        TestHttp bossHttp = platform("boss");
        long id = insertUser("dis1", 1, DEPT_A);
        TestHttp session = loginAs("platform", "dis1");

        TestHttp.Response off = bossHttp.put(USERS + "/" + id + "/status", body("status", 1));
        assertThat(off.status()).isEqualTo(200);
        assertThat(off.json().path("data").path("status").asInt()).isEqualTo(1);
        assertThat(session.get("/api/v1/auth/me").status()).isEqualTo(401);

        TestHttp blocked = new TestHttp(port);
        blocked.fetchCsrf();
        TestHttp.Response denied = blocked.post("/api/v1/auth/login", TestHttp.login("platform", "dis1", PASSWORD));
        assertThat(denied.status()).isEqualTo(401);
        assertThat(denied.code()).isEqualTo(2002);

        assertThat(bossHttp.put(USERS + "/" + id + "/status", body("status", 0)).status()).isEqualTo(200);
        assertThat(loginAs("platform", "dis1").get("/api/v1/auth/me").status()).isEqualTo(200);
        assertThat(bossHttp.put(USERS + "/" + id + "/status", body("status", 7)).status()).as("状态只能是 0 或 1").isEqualTo(400);
    }

    @Test
    void resetPasswordGeneratesAOneTimePasswordForcesAChangeAndKillsSessions() {
        TestHttp bossHttp = platform("boss");
        long id = insertUser("rp1", 1, DEPT_A);
        TestHttp oldSession = loginAs("platform", "rp1");

        TestHttp.Response r = bossHttp.post(USERS + "/" + id + "/reset-password", "{}");
        assertThat(r.status()).as(r.body()).isEqualTo(200);
        String generated = r.json().path("data").path("generatedPassword").asText();
        assertThat(generated).hasSizeGreaterThanOrEqualTo(10);

        assertThat(oldSession.get("/api/v1/auth/me").status()).as("重置后旧会话失效").isEqualTo(401);
        TestHttp stale = new TestHttp(port);
        stale.fetchCsrf();
        assertThat(stale.post("/api/v1/auth/login", TestHttp.login("platform", "rp1", PASSWORD)).code()).as("旧密码失效").isEqualTo(2002);

        TestHttp fresh = loginAs("platform", "rp1", generated);
        assertThat(fresh.get("/api/v1/auth/me").json().path("data").path("mustChangePassword").asBoolean()).isTrue();
        TestHttp.Response blocked = fresh.get(USERS);
        assertThat(blocked.status()).as("重置后必须先改密").isEqualTo(403);
        assertThat(blocked.code()).isEqualTo(2005);

        // 管理员自己指定密码:响应里不回显,也要满足密码策略
        assertThat(bossHttp.post(USERS + "/" + id + "/reset-password", body("newPassword", "short1")).code()).isEqualTo(2007);
        TestHttp.Response explicit = bossHttp.post(USERS + "/" + id + "/reset-password", body("newPassword", "Another-Passw0rd"));
        assertThat(explicit.status()).isEqualTo(200);
        assertThat(explicit.json().path("data").path("generatedPassword").isMissingNode()).isTrue();
        assertThat(loginAs("platform", "rp1", "Another-Passw0rd")).isNotNull();
    }

    @Test
    void unlockClearsTheLockout() {
        TestHttp bossHttp = platform("boss");
        long id = insertUser("lk1", 1, DEPT_A);
        jdbc.update("UPDATE sys_user SET failed_login_count = 5, locked_until = DATE_ADD(UTC_TIMESTAMP(3), INTERVAL 1 HOUR) WHERE id = ?", id);

        TestHttp locked = new TestHttp(port);
        locked.fetchCsrf();
        assertThat(locked.post("/api/v1/auth/login", TestHttp.login("platform", "lk1", PASSWORD)).code()).isEqualTo(2002);

        assertThat(bossHttp.post(USERS + "/" + id + "/unlock", null).status()).isEqualTo(200);
        assertThat(loginAs("platform", "lk1")).isNotNull();
    }

    @Test
    void forceLogoutKicksEverySessionOfTheTarget() {
        TestHttp bossHttp = platform("boss");
        insertUser("fl1", 1, DEPT_A);
        long id = userId("fl1", 1);
        TestHttp one = loginAs("platform", "fl1");
        TestHttp two = loginAs("platform", "fl1");

        TestHttp.Response r = bossHttp.post(USERS + "/" + id + "/force-logout", null);
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.json().path("data").path("kickedSessions").asInt()).isEqualTo(2);
        assertThat(one.get("/api/v1/auth/me").status()).isEqualTo(401);
        assertThat(two.get("/api/v1/auth/me").status()).isEqualTo(401);
    }

    // ------------------------------------------------------------------ 自我保护

    @Test
    void administratorsCannotLockOrElevateThemselves() {
        TestHttp bossHttp = platform("boss");
        String self = USERS + "/" + boss;
        assertThat(bossHttp.put(self + "/status", body("status", 1)).status()).isEqualTo(403);
        assertThat(bossHttp.delete(self).status()).isEqualTo(403);
        assertThat(bossHttp.put(self + "/roles", body("roleIds", List.of())).status()).isEqualTo(403);
        assertThat(bossHttp.post(self + "/reset-password", "{}").status()).isEqualTo(403);
        assertThat(bossHttp.post(self + "/force-logout", null).status()).isEqualTo(403);
        assertThat(bossHttp.put(self, body("deptId", DEPT_B)).status()).as("自己换部门会改变自己的数据范围").isEqualTo(403);

        assertThat(bossHttp.put(self, body("remark", "自己改备注是允许的")).status()).isEqualTo(200);
        assertThat(bossHttp.get("/api/v1/auth/me").status()).as("自己仍然在线").isEqualTo(200);
        assertThat(count("SELECT COUNT(*) FROM sys_user_role WHERE user_id = ?", boss)).isEqualTo(1);
    }

    @Test
    void tenantUserCapacityIsEnforced() {
        TestHttp t10 = loginAs("t10", "t10admin");
        jdbc.update("UPDATE sys_tenant SET max_users = (SELECT COUNT(*) FROM sys_user WHERE tenant_id = 10 AND deleted = 0) WHERE id = 10");
        try {
            TestHttp.Response full = t10.post(USERS, newUser("cap1", 8201));
            assertThat(full.status()).isEqualTo(409);
            assertThat(full.json().path("message").asText()).contains("上限");
        } finally {
            jdbc.update("UPDATE sys_tenant SET max_users = -1 WHERE id = 10");
        }
        assertThat(t10.post(USERS, newUser("cap1", 8201)).status()).isEqualTo(200);
    }

    // ------------------------------------------------------------------ 数据范围

    @Test
    void dataScopeLimitsListGetCreateUpdateAndDeleteAndTotalsAreScopedToo() {
        TestHttp limitedHttp = platform("limited");
        List<Long> expected = jdbc.queryForList(
                "SELECT id FROM sys_user WHERE tenant_id = 1 AND deleted = 0 AND dept_id IN (?, ?)", Long.class, DEPT_A, DEPT_A_CHILD);

        TestHttp.Response r = limitedHttp.get(USERS + "?size=200");
        assertThat(ids(r, "data.records")).containsExactlyInAnyOrderElementsOf(expected);
        assertThat(r.json().path("data").path("total").asInt()).as("总数也只统计范围内的用户,不能泄漏范围外的数量")
                .isEqualTo(expected.size());

        assertThat(limitedHttp.get(USERS + "/" + a3).status()).as("子部门在范围内").isEqualTo(200);
        assertThat(limitedHttp.get(USERS + "/" + b1).status()).isEqualTo(404);
        assertThat(limitedHttp.get(USERS + "/" + boss).status()).isEqualTo(404);
        assertThat(limitedHttp.put(USERS + "/" + b1, body("nickname", "hacked")).status()).isEqualTo(404);
        assertThat(limitedHttp.delete(USERS + "/" + b1).status()).isEqualTo(404);
        assertThat(row("SELECT nickname FROM sys_user WHERE id = ?", b1).get("nickname")).isEqualTo("b1");
        assertThat(limitedHttp.post(USERS, newUser("ds_out", DEPT_B)).status()).as("不能在范围外的部门新增用户").isEqualTo(404);
        assertThat(limitedHttp.post(USERS, newUser("ds_in", DEPT_A_CHILD)).status()).isEqualTo(200);
    }

    // ------------------------------------------------------------------ 防越权

    @Test
    void cannotManageUsersWhoseAuthorityExceedsYourOwn() {
        TestHttp limitedHttp = platform("limited");
        String target = USERS + "/" + peer;      // peer 在可见范围内,但持有租户管理员角色,权限高于 limited
        String hashBefore = (String) row("SELECT password FROM sys_user WHERE id = ?", peer).get("password");

        TestHttp.Response reset = limitedHttp.post(target + "/reset-password", "{}");
        assertThat(reset.status()).isEqualTo(403);
        assertThat(reset.json().path("message").asText()).contains("权限");
        assertThat(limitedHttp.put(target + "/status", body("status", 1)).status()).isEqualTo(403);
        assertThat(limitedHttp.put(target, body("nickname", "owned")).status()).isEqualTo(403);
        assertThat(limitedHttp.delete(target).status()).isEqualTo(403);
        assertThat(limitedHttp.put(target + "/roles", body("roleIds", List.of())).status()).isEqualTo(403);
        assertThat(limitedHttp.post(target + "/force-logout", null).status()).isEqualTo(403);
        assertThat(limitedHttp.post(target + "/unlock", null).status()).isEqualTo(403);

        assertThat(row("SELECT password, status, nickname FROM sys_user WHERE id = ?", peer))
                .containsEntry("password", hashBefore).containsEntry("nickname", "peer");
        assertThat(count("SELECT COUNT(*) FROM sys_user_role WHERE user_id = ? AND role_id = 1", peer)).isEqualTo(1);
    }

    @Test
    void cannotAssignRolesBeyondYourOwnPermissionsOrDataScope() {
        TestHttp limitedHttp = platform("limited");
        long target = insertUser("assign_target", 1, DEPT_A);

        assertThat(limitedHttp.post(USERS, body("username", "elev1", "password", PASSWORD, "nickname", "x", "deptId", DEPT_A,
                "roleIds", List.of(TENANT_ADMIN_ROLE))).status()).as("新增时直接授予租户管理员").isEqualTo(403);

        long beyondPermissions = role(1, "r_beyond_perm", 4, 1001, 1006);        // 1006 菜单管理:limited 没有
        long beyondScope = role(1, "r_beyond_scope", 1, 1001);                   // 数据范围「全部」:比 limited 宽
        long within = role(1, "r_within", 3, 1001, 1003);
        long disabled = role(1, "r_off", 4, 1001);
        jdbc.update("UPDATE sys_role SET status = 1 WHERE id = ?", disabled);

        String assign = USERS + "/" + target + "/roles";
        TestHttp.Response perm = limitedHttp.put(assign, body("roleIds", List.of(beyondPermissions)));
        assertThat(perm.status()).isEqualTo(403);
        assertThat(perm.json().path("message").asText()).contains("system:menu:list");
        TestHttp.Response scope = limitedHttp.put(assign, body("roleIds", List.of(beyondScope)));
        assertThat(scope.status()).isEqualTo(403);
        assertThat(scope.json().path("message").asText()).contains("数据范围");
        assertThat(limitedHttp.put(assign, body("roleIds", List.of(disabled))).status()).as("停用的角色不能分配").isEqualTo(400);
        assertThat(count("SELECT COUNT(*) FROM sys_user_role WHERE user_id = ?", target)).isZero();

        assertThat(limitedHttp.put(assign, body("roleIds", List.of(within))).status()).isEqualTo(200);
        assertThat(count("SELECT COUNT(*) FROM sys_user_role WHERE user_id = ? AND role_id = ?", target, within)).isEqualTo(1);
        assertThat(Set.copyOf(jdbc.queryForList("SELECT role_id FROM sys_user_role WHERE user_id = ?", Long.class, target)))
                .containsExactly(within);
    }
}
