package com.shi.saas.server;

import com.shi.saas.framework.security.PermissionVersionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 权限即时生效:角色、用户角色、部门变更之后,<b>在线用户不重新登录</b>,下一次请求就按新权限鉴权。
 * 全部走真实 HTTP + 真实 Redis(权限版本号存放在 Redis)。
 */
class PermissionLiveReloadTest extends AdminTestBase {

    private static final String REFRESHED = "X-Permission-Refreshed";

    @Autowired
    PermissionVersionService versions;
    @Autowired
    PlatformTransactionManager transactionManager;

    private static boolean refreshed(TestHttp.Response response) {
        return response.header(REFRESHED).map("true"::equals).orElse(false);
    }

    @Test
    void changingARolesMenusTakesEffectForOnlineUsersWithoutRelogin() {
        TestHttp bossHttp = platform("boss");
        long role = role(1, "live_menus", 4, 1003);                    // 部门列表
        insertUser("live1", 1, DEPT_ROOT, role);
        TestHttp live = loginAs("platform", "live1");

        TestHttp.Response before = live.get("/api/v1/system/depts");
        assertThat(before.status()).isEqualTo(200);
        assertThat(refreshed(before)).as("没有变更时不触发重载").isFalse();

        assertThat(bossHttp.put("/api/v1/system/roles/" + role + "/menus", body("menuIds", List.of())).status()).isEqualTo(200);

        TestHttp.Response revoked = live.get("/api/v1/system/depts");
        assertThat(revoked.status()).as("同一个会话,权限被收回后立即 403").isEqualTo(403);
        assertThat(revoked.code()).isEqualTo(2001);
        assertThat(refreshed(revoked)).as("重载发生时通知前端刷新菜单").isTrue();
        assertThat(live.get("/api/v1/auth/me").json().path("data").path("permissions")).isEmpty();
        assertThat(refreshed(live.get("/api/v1/auth/me"))).as("重载只发生一次").isFalse();

        assertThat(bossHttp.put("/api/v1/system/roles/" + role + "/menus", body("menuIds", List.of(1003))).status()).isEqualTo(200);
        TestHttp.Response granted = live.get("/api/v1/system/depts");
        assertThat(granted.status()).as("重新授权后立即恢复").isEqualTo(200);
        assertThat(refreshed(granted)).isTrue();
    }

    @Test
    void assigningAndRemovingRolesTakesEffectImmediately() {
        TestHttp bossHttp = platform("boss");
        long role = role(1, "live_assign", 4, 1003);
        long user = insertUser("live2", 1, DEPT_ROOT);
        TestHttp live = loginAs("platform", "live2");
        assertThat(live.get("/api/v1/system/depts").status()).as("还没有角色").isEqualTo(403);

        assertThat(bossHttp.put("/api/v1/system/users/" + user + "/roles", body("roleIds", List.of(role))).status()).isEqualTo(200);
        assertThat(live.get("/api/v1/system/depts").status()).isEqualTo(200);

        assertThat(bossHttp.put("/api/v1/system/users/" + user + "/roles", body("roleIds", List.of())).status()).isEqualTo(200);
        assertThat(live.get("/api/v1/system/depts").status()).isEqualTo(403);
    }

    @Test
    void disablingARoleTakesEffectImmediately() {
        TestHttp bossHttp = platform("boss");
        long role = role(1, "live_disable", 4, 1003);
        insertUser("live3", 1, DEPT_ROOT, role);
        TestHttp live = loginAs("platform", "live3");
        assertThat(live.get("/api/v1/system/depts").status()).isEqualTo(200);

        assertThat(bossHttp.put("/api/v1/system/roles/" + role, body("status", 1)).status()).isEqualTo(200);
        assertThat(live.get("/api/v1/system/depts").status()).isEqualTo(403);

        assertThat(bossHttp.put("/api/v1/system/roles/" + role, body("status", 0)).status()).isEqualTo(200);
        assertThat(live.get("/api/v1/system/depts").status()).isEqualTo(200);
    }

    @Test
    void changingARolesDataScopeTakesEffectImmediately() {
        TestHttp bossHttp = platform("boss");
        long role = role(1, "live_scope", 3, 1003);                    // 仅本部门
        insertUser("live4", 1, DEPT_A, role);
        TestHttp live = loginAs("platform", "live4");
        assertThat(ids(live.get("/api/v1/system/depts"), "data")).containsExactly(DEPT_A);

        TestHttp.Response set = bossHttp.put("/api/v1/system/roles/" + role + "/data-scope", body("dataScope", 2));
        assertThat(set.status()).as(set.body()).isEqualTo(200);
        assertThat(ids(live.get("/api/v1/system/depts"), "data")).containsExactlyInAnyOrder(DEPT_A, DEPT_A_CHILD);

        assertThat(bossHttp.put("/api/v1/system/roles/" + role + "/data-scope",
                body("dataScope", 5, "deptIds", List.of(DEPT_B))).status()).isEqualTo(200);
        assertThat(ids(live.get("/api/v1/system/depts"), "data")).containsExactly(DEPT_B);
    }

    @Test
    void movingAUserToAnotherDepartmentChangesTheirDataScopeImmediately() {
        TestHttp bossHttp = platform("boss");
        long role = role(1, "live_dept", 3, 1001);                     // 用户列表,仅本部门
        long mover = insertUser("mover", 1, DEPT_A, role);
        TestHttp live = loginAs("platform", "mover");

        List<Long> inA = ids(live.get("/api/v1/system/users?size=200"), "data.records");
        assertThat(inA).contains(a1, mover).doesNotContain(b1);

        assertThat(bossHttp.put("/api/v1/system/users/" + mover, body("deptId", DEPT_B)).status()).isEqualTo(200);

        List<Long> inB = ids(live.get("/api/v1/system/users?size=200"), "data.records");
        assertThat(inB).as("部门变化后数据范围随之变化").contains(b1, mover).doesNotContain(a1);
    }

    @Test
    void reloadNoticesADisabledAccountEvenIfTheKickWasMissed() {
        long user = insertUser("live5", 1, DEPT_ROOT, role(1, "live_off", 4, 1003));
        TestHttp live = loginAs("platform", "live5");
        assertThat(live.get("/api/v1/system/depts").status()).isEqualTo(200);

        // 模拟"踢人失败":直接改库并推进版本,但不踢会话
        jdbc.update("UPDATE sys_user SET status = 1 WHERE id = ?", user);
        versions.bumpUser(1, user);

        assertThat(live.get("/api/v1/system/depts").status()).as("重载时发现账号已停用,会话被结束").isEqualTo(401);
        assertThat(live.get("/api/v1/auth/me").status()).isEqualTo(401);
    }

    @Test
    void globalVersionBumpReloadsEveryOnlineUser() {
        insertUser("live6", 1, DEPT_ROOT, role(1, "live_global", 4, 1003));
        TestHttp live = loginAs("platform", "live6");
        assertThat(refreshed(live.get("/api/v1/system/depts"))).isFalse();

        versions.bumpGlobal();     // 例如菜单或套餐发生变化

        assertThat(refreshed(live.get("/api/v1/system/depts"))).isTrue();
        assertThat(refreshed(live.get("/api/v1/system/depts"))).isFalse();
    }

    @Test
    void versionIsBumpedOnlyAfterTheTransactionCommits() {
        long user = insertUser("live7", 1, DEPT_ROOT);
        TransactionTemplate tx = new TransactionTemplate(transactionManager);

        String start = versions.current(1, user);
        tx.executeWithoutResult(status -> {
            versions.bumpUser(1, user);
            assertThat(versions.current(1, user)).as("提交之前其他请求看不到版本变化").isEqualTo(start);
        });
        String committed = versions.current(1, user);
        assertThat(committed).as("提交之后版本推进").isNotEqualTo(start);

        tx.executeWithoutResult(status -> {
            versions.bumpUser(1, user);
            status.setRollbackOnly();
        });
        assertThat(versions.current(1, user)).as("回滚不推进版本").isEqualTo(committed);
    }

    @Test
    void aRejectedGrantLeavesRoleMenusAndVersionUntouched() {
        TestHttp bossHttp = platform("boss");
        long role = role(1, "live_rollback", 4, 1003);
        long user = insertUser("live8", 1, DEPT_ROOT, role);
        String start = versions.current(1, user);

        // 授予不存在的菜单:校验失败,整体回滚
        assertThat(bossHttp.put("/api/v1/system/roles/" + role + "/menus", body("menuIds", List.of(1003, 987654321L))).status())
                .isEqualTo(400);
        assertThat(versions.current(1, user)).isEqualTo(start);
        assertThat(jdbc.queryForList("SELECT menu_id FROM sys_role_menu WHERE role_id = ?", Long.class, role)).containsExactly(1003L);
    }
}
