package com.shi.saas.server;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 角色管理与菜单授权:增删改查、套餐交集校验、内置角色保护、防越权授权、数据范围。 */
class RoleAdminTest extends AdminTestBase {

    private static final String ROLES = "/api/v1/system/roles";

    private long createRole(TestHttp http, String code) {
        TestHttp.Response r = http.post(ROLES, body("code", code, "name", "角色-" + code));
        assertThat(r.status()).as(r.body()).isEqualTo(200);
        return idOf(r, "data.id");
    }

    // ------------------------------------------------------------------ 增删改查

    @Test
    void newRolesStartWithNoMenusAndTheNarrowestDataScope() {
        TestHttp bossHttp = platform("boss");
        long id = createRole(bossHttp, "role_new1");

        TestHttp.Response detail = bossHttp.get(ROLES + "/" + id);
        assertThat(detail.status()).isEqualTo(200);
        assertThat(detail.json().path("data").path("menuIds")).isEmpty();
        assertThat(detail.json().path("data").path("role").path("dataScope").asInt()).as("默认仅本人(最小权限)").isEqualTo(4);
        assertThat(detail.json().path("data").path("role").path("type").asInt()).as("自定义角色").isEqualTo(2);

        TestHttp.Response duplicate = bossHttp.post(ROLES, body("code", "ROLE_NEW1", "name", "x"));
        assertThat(duplicate.status()).as("编码在租户内唯一(不区分大小写)").isEqualTo(409);
        assertThat(bossHttp.post(ROLES, body("code", "1bad", "name", "x")).code()).as("编码格式").isEqualTo(1000);
        assertThat(bossHttp.post(ROLES, body("code", "role_new1", "name", "x", "dataScope", 1, "type", 1, "tenantId", 999)).status())
                .as("重复编码").isEqualTo(409);
    }

    @Test
    void clientSuppliedTypeScopeAndTenantAreIgnoredOnCreate() {
        TestHttp bossHttp = platform("boss");
        TestHttp.Response r = bossHttp.post(ROLES, body("code", "role_sneaky", "name", "x", "dataScope", 1, "type", 1, "tenantId", 999,
                "status", 1));
        assertThat(r.status()).isEqualTo(200);
        var row = row("SELECT tenant_id, type, data_scope, status FROM sys_role WHERE id = ?", idOf(r, "data.id"));
        assertThat(((Number) row.get("tenant_id")).longValue()).isEqualTo(1L);
        assertThat(((Number) row.get("type")).intValue()).isEqualTo(2);
        assertThat(((Number) row.get("data_scope")).intValue()).isEqualTo(4);
        assertThat(((Number) row.get("status")).intValue()).isZero();
    }

    @Test
    void listIsPagedAndFilteredAndOptionsOnlyContainEnabledRoles() {
        TestHttp bossHttp = platform("boss");
        for (int i = 1; i <= 3; i++) {
            createRole(bossHttp, "role_page_" + i);
        }
        TestHttp.Response page = bossHttp.get(ROLES + "?keyword=role_page&size=2");
        assertThat(page.json().path("data").path("total").asInt()).isEqualTo(3);
        assertThat(page.json().path("data").path("records")).hasSize(2);
        assertThat(bossHttp.get(ROLES + "?keyword=role%25page").json().path("data").path("total").asInt()).as("通配符被转义").isZero();

        long off = createRole(bossHttp, "role_page_off");
        assertThat(bossHttp.put(ROLES + "/" + off, body("status", 1)).status()).isEqualTo(200);
        assertThat(texts(bossHttp.get(ROLES + "/options"), "data", "code")).contains("role_page_1").doesNotContain("role_page_off");
        assertThat(bossHttp.get(ROLES + "?status=1&keyword=role_page").json().path("data").path("total").asInt()).isEqualTo(1);
    }

    @Test
    void updateChangesOnlyProvidedFieldsAndTheCodeIsImmutable() {
        TestHttp bossHttp = platform("boss");
        long id = createRole(bossHttp, "role_upd1");
        TestHttp.Response r = bossHttp.put(ROLES + "/" + id, body("name", "新名称", "code", "role_changed", "sort", 7));
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.json().path("data").path("name").asText()).isEqualTo("新名称");
        assertThat(r.json().path("data").path("code").asText()).isEqualTo("role_upd1");
        assertThat(r.json().path("data").path("sort").asInt()).isEqualTo(7);
        assertThat(bossHttp.put(ROLES + "/987654321", body("name", "x")).status()).isEqualTo(404);
    }

    @Test
    void deleteIsRefusedWhileAssignedThenLogicalAndRemovesGrants() {
        TestHttp bossHttp = platform("boss");
        long id = createRole(bossHttp, "role_del1");
        assertThat(bossHttp.put(ROLES + "/" + id + "/menus", body("menuIds", List.of(1001))).status()).isEqualTo(200);
        assertThat(bossHttp.put(ROLES + "/" + id + "/data-scope", body("dataScope", 5, "deptIds", List.of(DEPT_B))).status()).isEqualTo(200);
        long holder = insertUser("role_del_holder", 1, DEPT_B, id);

        TestHttp.Response refused = bossHttp.delete(ROLES + "/" + id);
        assertThat(refused.status()).isEqualTo(409);
        assertThat(refused.json().path("message").asText()).contains("已分配");

        jdbc.update("DELETE FROM sys_user_role WHERE user_id = ?", holder);
        assertThat(bossHttp.delete(ROLES + "/" + id).status()).isEqualTo(200);
        assertThat(((Number) row("SELECT deleted FROM sys_role WHERE id = ?", id).get("deleted")).longValue()).isEqualTo(id);
        assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = ?", id)).isZero();
        assertThat(count("SELECT COUNT(*) FROM sys_role_dept WHERE role_id = ?", id)).isZero();
        assertThat(bossHttp.get(ROLES + "/" + id).status()).isEqualTo(404);
        assertThat(bossHttp.post(ROLES, body("code", "role_del1", "name", "重建")).status()).as("逻辑删除后可重建同编码").isEqualTo(200);
    }

    @Test
    void sameRoleCodeIsAllowedInDifferentTenantsAndRolesAreInvisibleAcrossTenants() {
        TestHttp bossHttp = platform("boss");
        TestHttp t10 = loginAs("t10", "t10admin");
        long platformRole = createRole(bossHttp, "role_shared_code");
        long t10Role = createRole(t10, "role_shared_code");

        assertThat(t10.get(ROLES + "/" + platformRole).status()).as("其他租户的角色表现为不存在").isEqualTo(404);
        assertThat(t10.put(ROLES + "/" + platformRole, body("name", "hijack")).status()).isEqualTo(404);
        assertThat(t10.delete(ROLES + "/" + platformRole).status()).isEqualTo(404);
        assertThat(t10.put(ROLES + "/" + platformRole + "/menus", body("menuIds", List.of(1001))).status()).isEqualTo(404);
        assertThat(texts(t10.get(ROLES + "?size=200"), "data.records", "code")).doesNotContain("r_limited");
        assertThat(t10Role).isNotEqualTo(platformRole);
    }

    // ------------------------------------------------------------------ 内置角色

    @Test
    void builtInRolesCannotBeDisabledDeletedOrRegrantedButUsersKeepWorking() {
        TestHttp bossHttp = platform("boss");
        String builtin = ROLES + "/" + TENANT_ADMIN_ROLE;
        int menusBefore = count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 1");

        assertThat(bossHttp.delete(builtin).status()).isEqualTo(403);
        assertThat(bossHttp.put(builtin, body("status", 1)).status()).isEqualTo(403);
        assertThat(bossHttp.put(builtin + "/menus", body("menuIds", List.of(1001))).status()).isEqualTo(403);
        assertThat(bossHttp.put(builtin + "/data-scope", body("dataScope", 4)).status()).isEqualTo(403);

        assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 1")).isEqualTo(menusBefore);
        assertThat(count("SELECT status FROM sys_role WHERE id = 1")).isZero();
        assertThat(bossHttp.get("/api/v1/auth/me").status()).as("管理员没有把自己锁在门外").isEqualTo(200);
    }

    // ------------------------------------------------------------------ 菜单授权

    @Test
    void assignMenusReplacesTheSetAndRejectsUnknownOrDisabledMenus() {
        TestHttp bossHttp = platform("boss");
        long id = createRole(bossHttp, "role_menus1");
        String menus = ROLES + "/" + id + "/menus";

        TestHttp.Response first = bossHttp.put(menus, body("menuIds", List.of(1001, 1101, 1101)));
        assertThat(first.status()).as(first.body()).isEqualTo(200);
        assertThat(first.json().path("data").path("menuIds")).hasSize(2);

        TestHttp.Response second = bossHttp.put(menus, body("menuIds", List.of(1003)));
        assertThat(second.json().path("data").path("menuIds").get(0).asLong()).isEqualTo(1003L);
        assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = ?", id)).as("整体替换,不是追加").isEqualTo(1);

        assertThat(bossHttp.put(menus, body("menuIds", List.of(1003, 987654321L))).status()).isEqualTo(400);
        jdbc.update("UPDATE sys_menu SET status = 1 WHERE id = 1006");
        try {
            assertThat(bossHttp.put(menus, body("menuIds", List.of(1006))).status()).as("已停用的菜单").isEqualTo(400);
        } finally {
            jdbc.update("UPDATE sys_menu SET status = 0 WHERE id = 1006");
        }
        assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = ?", id)).as("失败不改变原授权").isEqualTo(1);
        assertThat(bossHttp.put(menus, "{}").status()).as("menuIds 必填").isEqualTo(400);
    }

    @Test
    void menusOutsideTheTenantPackageAreRejectedNotSilentlyIgnored() {
        TestHttp t10 = loginAs("t10", "t10admin");
        long id = createRole(t10, "role_pkg1");

        TestHttp.Response outside = t10.put(ROLES + "/" + id + "/menus", body("menuIds", List.of(1001, 1007)));   // 1007 租户管理:不在套餐 900
        assertThat(outside.status()).isEqualTo(400);
        assertThat(outside.json().path("message").asText()).contains("套餐").contains("1007");
        assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = ?", id)).isZero();

        assertThat(t10.put(ROLES + "/" + id + "/menus", body("menuIds", List.of(1001, 1101))).status()).isEqualTo(200);
    }

    @Test
    void assignableMenusAreThePackageIntersectedWithWhatTheOperatorCanGrant() {
        TestHttp bossHttp = platform("boss");
        TestHttp t10 = loginAs("t10", "t10admin");
        TestHttp limitedHttp = platform("limited");

        List<Long> forBoss = ids(bossHttp.get(ROLES + "/assignable-menus"), "data");
        assertThat(forBoss).contains(1001L, 1006L, 1007L, 1105L);

        List<Long> forT10 = ids(t10.get(ROLES + "/assignable-menus"), "data");
        assertThat(forT10).containsExactlyInAnyOrderElementsOf(
                java.util.Arrays.stream(T10_PACKAGE_MENUS).boxed().toList());

        List<Long> forLimited = ids(limitedHttp.get(ROLES + "/assignable-menus"), "data");
        assertThat(forLimited).contains(1001L, 1204L).doesNotContain(1006L, 1007L, 1005L);
    }

    @Test
    void youCannotGrantPermissionsYouDoNotHaveOrEditRolesStrongerThanYou() {
        TestHttp limitedHttp = platform("limited");
        long id = createRole(limitedHttp, "role_by_limited");
        String menus = ROLES + "/" + id + "/menus";

        TestHttp.Response tooMuch = limitedHttp.put(menus, body("menuIds", List.of(1001, 1006)));      // 菜单管理:limited 没有
        assertThat(tooMuch.status()).isEqualTo(403);
        assertThat(tooMuch.json().path("message").asText()).contains("system:menu:list");
        assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = ?", id)).isZero();
        assertThat(limitedHttp.put(menus, body("menuIds", List.of(1001, 1003))).status()).isEqualTo(200);

        long stronger = role(1, "role_stronger", 4, 1001, 1006);
        assertThat(limitedHttp.put(ROLES + "/" + stronger, body("name", "改名")).status()).as("修改权限更高的角色").isEqualTo(403);
        assertThat(limitedHttp.delete(ROLES + "/" + stronger).status()).isEqualTo(403);
        assertThat(limitedHttp.put(ROLES + "/" + stronger + "/menus", body("menuIds", List.of())).status()).isEqualTo(403);
        assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id = ?", stronger)).isEqualTo(2);
    }

    // ------------------------------------------------------------------ 数据范围

    @Test
    void dataScopeRulesCustomNeedsDepartmentsAndCannotExceedYourOwn() {
        TestHttp bossHttp = platform("boss");
        TestHttp limitedHttp = platform("limited");        // 数据范围:本部门及以下(甲)
        long id = createRole(limitedHttp, "role_scope1");
        String scope = ROLES + "/" + id + "/data-scope";

        assertThat(limitedHttp.put(scope, body("dataScope", 1)).status()).as("不能比自己更宽").isEqualTo(403);
        assertThat(limitedHttp.put(scope, body("dataScope", 2)).status()).isEqualTo(200);
        assertThat(limitedHttp.put(scope, body("dataScope", 3)).status()).isEqualTo(200);
        assertThat(limitedHttp.put(scope, body("dataScope", 5)).status()).as("自定义必须指定部门").isEqualTo(400);
        assertThat(limitedHttp.put(scope, body("dataScope", 5, "deptIds", List.of(DEPT_B))).status())
                .as("自定义部门必须在自己可见的范围内").isEqualTo(403);
        assertThat(limitedHttp.put(scope, body("dataScope", 5, "deptIds", List.of(987654321L))).status()).isEqualTo(400);

        TestHttp.Response custom = limitedHttp.put(scope, body("dataScope", 5, "deptIds", List.of(DEPT_A, DEPT_A_CHILD)));
        assertThat(custom.status()).as(custom.body()).isEqualTo(200);
        assertThat(custom.json().path("data").path("deptIds")).hasSize(2);

        // 改回非自定义:自定义部门同时被清掉
        assertThat(bossHttp.put(scope, body("dataScope", 4, "deptIds", List.of(DEPT_B))).status()).isEqualTo(200);
        assertThat(count("SELECT COUNT(*) FROM sys_role_dept WHERE role_id = ?", id)).isZero();
        assertThat(bossHttp.put(scope, body("dataScope", 9)).status()).as("取值范围 1-5").isEqualTo(400);
    }

    @Test
    void customScopeCannotReferenceDepartmentsOfAnotherTenant() {
        TestHttp t10 = loginAs("t10", "t10admin");
        long id = createRole(t10, "role_scope_t10");
        TestHttp.Response r = t10.put(ROLES + "/" + id + "/data-scope", body("dataScope", 5, "deptIds", List.of(DEPT_A)));
        assertThat(r.status()).as("平台租户的部门对租户 10 不存在").isEqualTo(400);
        assertThat(count("SELECT COUNT(*) FROM sys_role_dept WHERE role_id = ?", id)).isZero();
    }
}
