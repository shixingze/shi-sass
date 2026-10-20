package com.shi.saas.server;

import com.shi.saas.module.system.service.TenantExpirySweeper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 租户、套餐、菜单管理:创建租户时的初始数据、套餐与内置管理员角色的同步、授权变更对在线用户即时生效、
 * 平台专属功能的隔离、内置数据的保护。全部走真实 HTTP + 真实 MySQL + 真实 Redis。
 */
class TenantAdminTest extends AdminTestBase {

    private static final String TENANTS = "/api/v1/system/tenants";
    private static final String PACKAGES = "/api/v1/system/tenant-packages";
    private static final String MENUS = "/api/v1/system/menus";
    private static final String REFRESHED = "X-Permission-Refreshed";
    private static final String PAST = "2020-01-01T00:00:00";

    @Autowired
    TenantExpirySweeper sweeper;

    private record NewTenant(long id, String code, String admin, String password) {
    }

    // ------------------------------------------------------------------ 夹具

    private long createPackage(TestHttp http, String name, long... menuIds) {
        TestHttp.Response r = http.post(PACKAGES, body("name", name, "menuIds", Arrays.stream(menuIds).boxed().toList()));
        assertThat(r.status()).as(r.body()).isEqualTo(200);
        return idOf(r, "data.pkg.id");
    }

    /** 创建租户并取消"首次登录必须改密码",便于直接用初始管理员调用业务接口。 */
    private NewTenant createTenant(TestHttp http, String code, long packageId) {
        String admin = code + "_admin";
        TestHttp.Response r = http.post(TENANTS, body("code", code, "name", "租户-" + code, "packageId", packageId, "adminUsername", admin));
        assertThat(r.status()).as(r.body()).isEqualTo(200);
        long id = idOf(r, "data.tenant.id");
        String password = r.json().path("data").path("initialPassword").asText();
        jdbc.update("UPDATE sys_user SET must_change_password = 0 WHERE tenant_id = ? AND username = ?", id, admin);
        return new NewTenant(id, code, admin, password);
    }

    private List<Long> roleMenus(long tenantId, String roleCode) {
        return jdbc.queryForList("""
                SELECT rm.menu_id FROM sys_role_menu rm JOIN sys_role r ON r.id = rm.role_id
                 WHERE r.tenant_id = ? AND r.code = ? AND r.deleted = 0 ORDER BY rm.menu_id
                """, Long.class, tenantId, roleCode);
    }

    private List<Long> packageMenus(long packageId) {
        return jdbc.queryForList("SELECT menu_id FROM sys_package_menu WHERE package_id = ? ORDER BY menu_id", Long.class, packageId);
    }

    private TestHttp adminOf(NewTenant tenant) {
        return loginAs(tenant.code(), tenant.admin(), tenant.password());
    }

    private String updateBody(String name, long packageId, int status, Object expireAt, Object... more) {
        Object[] base = {"name", name, "packageId", packageId, "maxUsers", -1, "status", status, "expireAt", expireAt};
        Object[] all = Arrays.copyOf(base, base.length + more.length);
        System.arraycopy(more, 0, all, base.length, more.length);
        return body(all);
    }

    private static boolean refreshed(TestHttp.Response response) {
        return response.header(REFRESHED).map("true"::equals).orElse(false);
    }

    private TestHttp.Response tryLogin(String tenantCode, String username, String password) {
        TestHttp http = new TestHttp(port);
        http.fetchCsrf();
        return http.post("/api/v1/auth/login", TestHttp.login(tenantCode, username, password));
    }

    private long createMenu(TestHttp http, long parentId, String name, int type, String permission) {
        TestHttp.Response r = http.post(MENUS, type == 3
                ? body("parentId", parentId, "name", name, "type", type, "permission", permission)
                : body("parentId", parentId, "name", name, "type", type, "permission", permission, "path", "/t/" + name.toLowerCase()));
        assertThat(r.status()).as(r.body()).isEqualTo(200);
        return idOf(r, "data.id");
    }

    // ------------------------------------------------------------------ 创建租户

    @Test
    void creatingATenantBuildsRootDepartmentBuiltInRoleAndFirstAdmin() {
        TestHttp boss = platform("boss");
        long pkg = createPackage(boss, "pkg-create-1", 1001, 1101, 1003);

        TestHttp.Response created = boss.post(TENANTS, body("code", "tnt_c1", "name", "创建一号", "packageId", pkg,
                "adminUsername", "root_c1", "adminNickname", "一号管理员"));
        assertThat(created.status()).as(created.body()).isEqualTo(200);
        long tenantId = idOf(created, "data.tenant.id");
        String password = created.json().path("data").path("initialPassword").asText();
        assertThat(password).as("系统生成随机密码,只在创建时返回一次").hasSizeGreaterThanOrEqualTo(12);
        assertThat(created.json().path("data").path("tenant").path("packageName").asText()).isEqualTo("pkg-create-1");

        assertThat(count("SELECT COUNT(*) FROM sys_dept WHERE tenant_id = ? AND parent_id = 0 AND ancestors = ','", tenantId)).isEqualTo(1);
        var role = row("SELECT type, data_scope, status FROM sys_role WHERE tenant_id = ? AND code = 'tenant_admin'", tenantId);
        assertThat(((Number) role.get("type")).intValue()).as("内置角色").isEqualTo(1);
        assertThat(((Number) role.get("data_scope")).intValue()).as("全部数据").isEqualTo(1);
        assertThat(roleMenus(tenantId, "tenant_admin")).as("内置管理员角色 = 套餐全部菜单").containsExactly(1001L, 1003L, 1101L);
        var user = row("SELECT must_change_password, dept_id FROM sys_user WHERE tenant_id = ? AND username = 'root_c1'", tenantId);
        assertThat(((Number) user.get("must_change_password")).intValue()).as("首次登录必须改密码").isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM sys_user_role ur JOIN sys_role r ON r.id = ur.role_id WHERE ur.tenant_id = ? AND r.code = 'tenant_admin'", tenantId))
                .isEqualTo(1);

        TestHttp tenantAdmin = loginAs("tnt_c1", "root_c1", password);
        TestHttp.Response me = tenantAdmin.get("/api/v1/auth/me");
        assertThat(me.json().path("data").path("mustChangePassword").asBoolean()).isTrue();
        List<String> permissions = new java.util.ArrayList<>();
        me.json().path("data").path("permissions").forEach(p -> permissions.add(p.asText()));
        assertThat(permissions).as("有效权限 = 套餐菜单").containsExactlyInAnyOrder("system:user:list", "system:user:create", "system:dept:list");
    }

    @Test
    void creationIsValidatedAndCodeAndDomainAreUnique() {
        TestHttp boss = platform("boss");
        long pkg = createPackage(boss, "pkg-create-2", 1001);
        long disabled = createPackage(boss, "pkg-create-2-off", 1001);
        assertThat(boss.put(PACKAGES + "/" + disabled, body("status", 1)).status()).isEqualTo(200);
        NewTenant first = createTenant(boss, "tnt_c2", pkg);
        assertThat(boss.put(TENANTS + "/" + first.id(), updateBody("n", pkg, 0, null, "domain", "c2.example.com")).status()).isEqualTo(200);

        assertThat(boss.post(TENANTS, body("code", "TNT_C2", "name", "x", "packageId", pkg, "adminUsername", "a_x")).status())
                .as("编码不区分大小写唯一").isEqualTo(409);
        assertThat(boss.post(TENANTS, body("code", "tnt_c2y", "name", "x", "packageId", pkg, "adminUsername", "a_x",
                "domain", "c2.example.com")).status()).as("域名唯一").isEqualTo(409);
        assertThat(boss.post(TENANTS, body("code", "1bad", "name", "x", "packageId", pkg, "adminUsername", "a_x")).code()).isEqualTo(1000);
        assertThat(boss.post(TENANTS, body("code", "tnt_c2z", "name", "x", "packageId", 1, "adminUsername", "a_x")).status())
                .as("平台内置套餐只能给平台租户").isEqualTo(400);
        assertThat(boss.post(TENANTS, body("code", "tnt_c2z", "name", "x", "packageId", disabled, "adminUsername", "a_x")).status())
                .as("已停用的套餐").isEqualTo(400);
        assertThat(boss.post(TENANTS, body("code", "tnt_c2z", "name", "x", "packageId", 987654321L, "adminUsername", "a_x")).status())
                .as("套餐不存在").isEqualTo(400);
        assertThat(boss.post(TENANTS, body("code", "tnt_c2z", "name", "x", "packageId", pkg, "adminUsername", "a_x", "maxUsers", 0)).status())
                .as("账号上限 0 无意义").isEqualTo(400);
        assertThat(boss.post(TENANTS, body("code", "tnt_c2z", "name", "x", "packageId", pkg, "adminUsername", "a_x", "expireAt", PAST)).status())
                .as("到期时间必须在未来").isEqualTo(400);
        assertThat(boss.post(TENANTS, body("code", "tnt_c2z", "name", "x", "packageId", pkg, "adminUsername", "a_x", "adminPassword", "weak")).code())
                .as("初始管理员密码也要符合密码策略").isEqualTo(2007);
        assertThat(count("SELECT COUNT(*) FROM sys_tenant WHERE code IN ('tnt_c2z', 'tnt_c2y')")).as("失败的请求不留下半成品").isZero();
    }

    @Test
    void aSuppliedAdminPasswordIsUsedNeverReturnedAndNeverStored() {
        TestHttp boss = platform("boss");
        long pkg = createPackage(boss, "pkg-create-3", 1001);
        String secret = "Tenant-Admin-S3cret";

        TestHttp.Response created = boss.post(TENANTS, body("code", "tnt_c3", "name", "自带密码", "packageId", pkg,
                "adminUsername", "root_c3", "adminPassword", secret));
        assertThat(created.status()).as(created.body()).isEqualTo(200);
        assertThat(created.body()).doesNotContain(secret);
        assertThat(created.json().path("data").path("initialPassword").asText("")).as("自带密码时不再返回").isEmpty();
        assertThat(loginAs("tnt_c3", "root_c3", secret).get("/api/v1/auth/me").status()).isEqualTo(200);

        int hits = count("""
                SELECT COUNT(*) FROM sys_audit_log
                 WHERE CONCAT_WS('|', changes, request_params, error_message, request_uri, biz_id) LIKE CONCAT('%', ?, '%')
                """, secret);
        assertThat(hits).as("审计表里不应出现初始密码").isZero();
        assertThat(count("SELECT COUNT(*) FROM sys_audit_log WHERE tenant_id = 1 AND biz_type = 'tenant' AND action = '新增租户' AND biz_id = ?",
                idOf(created, "data.tenant.id"))).isEqualTo(1);
    }

    @Test
    void contactDetailsAreMaskedAndEchoingTheMaskDoesNotOverwriteThem() {
        TestHttp boss = platform("boss");
        long pkg = createPackage(boss, "pkg-contact", 1001);
        TestHttp.Response created = boss.post(TENANTS, body("code", "tnt_ct", "name", "联系人", "packageId", pkg, "adminUsername", "root_ct",
                "contactName", "张三丰收", "contactPhone", "13800001234"));
        long id = idOf(created, "data.tenant.id");
        assertThat(created.body()).doesNotContain("13800001234").doesNotContain("张三丰收");

        TestHttp.Response list = boss.get(TENANTS + "?keyword=tnt_ct");
        String maskedPhone = list.json().path("data").path("records").get(0).path("contactPhone").asText();
        String maskedName = list.json().path("data").path("records").get(0).path("contactName").asText();
        assertThat(maskedPhone).isEqualTo("138****1234");
        assertThat(maskedName).contains("*");

        assertThat(boss.put(TENANTS + "/" + id, updateBody("联系人二", pkg, 0, null,
                "contactName", maskedName, "contactPhone", maskedPhone)).status()).isEqualTo(200);
        var row = row("SELECT contact_name, contact_phone, name FROM sys_tenant WHERE id = ?", id);
        assertThat(row.get("contact_phone")).as("回显的脱敏值不会覆盖真实值").isEqualTo("13800001234");
        assertThat(row.get("contact_name")).isEqualTo("张三丰收");
        assertThat(row.get("name")).isEqualTo("联系人二");

        assertThat(boss.put(TENANTS + "/" + id, updateBody("联系人二", pkg, 0, null,
                "contactName", maskedName, "contactPhone", "13900005678")).status()).isEqualTo(200);
        assertThat(row("SELECT contact_phone FROM sys_tenant WHERE id = ?", id).get("contact_phone")).isEqualTo("13900005678");
    }

    // ------------------------------------------------------------------ 套餐 ↔ 内置管理员角色

    @Test
    void shrinkingAPackageSyncsTheBuiltInRolePrunesCustomRolesAndReloadsOnlineUsers() {
        TestHttp boss = platform("boss");
        long pkg = createPackage(boss, "pkg-sync-1", 1001, 1101, 1002, 1201, 1204, 1003);
        NewTenant tenant = createTenant(boss, "tnt_s1", pkg);
        TestHttp admin = adminOf(tenant);
        assertThat(admin.get("/api/v1/system/depts").status()).isEqualTo(200);
        assertThat(admin.get("/api/v1/system/roles").status()).isEqualTo(200);

        long custom = idOf(admin.post("/api/v1/system/roles", body("code", "ops", "name", "运维")), "data.id");
        assertThat(admin.put("/api/v1/system/roles/" + custom + "/menus", body("menuIds", List.of(1001, 1003))).status()).isEqualTo(200);
        assertThat(roleMenus(tenant.id(), "tenant_admin")).containsExactly(1001L, 1002L, 1003L, 1101L, 1201L, 1204L);

        // 收缩套餐:去掉角色管理、部门管理及其按钮
        TestHttp.Response shrunk = boss.put(PACKAGES + "/" + pkg, body("menuIds", List.of(1001, 1101)));
        assertThat(shrunk.status()).as(shrunk.body()).isEqualTo(200);

        assertThat(roleMenus(tenant.id(), "tenant_admin")).as("内置管理员角色随套餐收缩").containsExactly(1001L, 1101L);
        assertThat(roleMenus(tenant.id(), "ops")).as("其他角色超出套餐的菜单被收回").containsExactly(1001L);
        TestHttp.Response revoked = admin.get("/api/v1/system/depts");
        assertThat(revoked.status()).as("在线的租户管理员立即失去权限").isEqualTo(403);
        assertThat(refreshed(revoked)).isTrue();
        assertThat(admin.get("/api/v1/system/roles").status()).isEqualTo(403);
        assertThat(admin.get("/api/v1/system/users").status()).isEqualTo(200);

        // 再次扩大:内置角色同步得到新菜单;被收回的自定义授权不会悄悄复活
        assertThat(boss.put(PACKAGES + "/" + pkg, body("menuIds", List.of(1001, 1101, 1002, 1201, 1204, 1003))).status()).isEqualTo(200);
        assertThat(roleMenus(tenant.id(), "tenant_admin")).containsExactly(1001L, 1002L, 1003L, 1101L, 1201L, 1204L);
        assertThat(roleMenus(tenant.id(), "ops")).as("自定义角色不会自动获得新增的菜单").containsExactly(1001L);
        assertThat(admin.get("/api/v1/system/depts").status()).isEqualTo(200);
    }

    @Test
    void changingATenantsPackageResyncsItsAuthorization() {
        TestHttp boss = platform("boss");
        long small = createPackage(boss, "pkg-sync-2a", 1001);
        long large = createPackage(boss, "pkg-sync-2b", 1001, 1003, 1002, 1201, 1204);
        NewTenant tenant = createTenant(boss, "tnt_s2", small);
        TestHttp admin = adminOf(tenant);
        assertThat(admin.get("/api/v1/system/depts").status()).isEqualTo(403);

        TestHttp.Response up = boss.put(TENANTS + "/" + tenant.id(), updateBody("n", large, 0, null));
        assertThat(up.status()).as(up.body()).isEqualTo(200);
        assertThat(up.json().path("data").path("packageName").asText()).isEqualTo("pkg-sync-2b");
        assertThat(roleMenus(tenant.id(), "tenant_admin")).containsExactly(1001L, 1002L, 1003L, 1201L, 1204L);
        TestHttp.Response granted = admin.get("/api/v1/system/depts");
        assertThat(granted.status()).as("升级套餐后在线用户立即获得权限").isEqualTo(200);
        assertThat(refreshed(granted)).isTrue();

        long custom = idOf(admin.post("/api/v1/system/roles", body("code", "dept_only", "name", "部门")), "data.id");
        assertThat(admin.put("/api/v1/system/roles/" + custom + "/menus", body("menuIds", List.of(1003))).status()).isEqualTo(200);
        assertThat(boss.put(TENANTS + "/" + tenant.id(), updateBody("n", small, 0, null)).status()).isEqualTo(200);
        assertThat(roleMenus(tenant.id(), "tenant_admin")).containsExactly(1001L);
        assertThat(roleMenus(tenant.id(), "dept_only")).as("降级后超出新套餐的授权被收回").isEmpty();
        assertThat(admin.get("/api/v1/system/depts").status()).isEqualTo(403);
    }

    @Test
    void packageRulesPlatformOnlyMenusBuiltInPackageNamesAndInUseProtection() {
        TestHttp boss = platform("boss");

        for (long platformOnly : new long[]{1006, 1007, 1008, 1009, 1601, 1701, 1801}) {
            TestHttp.Response r = boss.post(PACKAGES, body("name", "pkg-bad-" + platformOnly, "menuIds", List.of(1001, platformOnly)));
            assertThat(r.status()).as("平台专属菜单 %d", platformOnly).isEqualTo(400);
            assertThat(r.json().path("message").asText()).contains("平台专属");
        }
        assertThat(boss.post(PACKAGES, body("name", "pkg-bad-x", "menuIds", List.of(987654321L))).status()).as("不存在的菜单").isEqualTo(400);
        assertThat(boss.post(PACKAGES, body("name", "pkg-bad-y")).status()).as("menuIds 必填").isEqualTo(400);
        jdbc.update("UPDATE sys_menu SET status = 1 WHERE id = 1005");
        try {
            assertThat(boss.post(PACKAGES, body("name", "pkg-bad-z", "menuIds", List.of(1005))).status()).as("已停用的菜单").isEqualTo(400);
        } finally {
            jdbc.update("UPDATE sys_menu SET status = 0 WHERE id = 1005");
        }

        long pkg = createPackage(boss, "pkg-rules", 1001);
        assertThat(boss.post(PACKAGES, body("name", "pkg-rules", "menuIds", List.of())).status()).as("名称唯一").isEqualTo(409);
        NewTenant used = createTenant(boss, "tnt_r1", pkg);
        TestHttp.Response inUse = boss.delete(PACKAGES + "/" + pkg);
        assertThat(inUse.status()).isEqualTo(409);
        assertThat(inUse.json().path("message").asText()).contains("1 个租户");
        assertThat(boss.get(PACKAGES + "?keyword=pkg-rules").json().path("data").path("records").get(0).path("tenantCount").asInt()).isEqualTo(1);

        // 内置套餐:可以改名,不能改菜单、停用、删除,也不出现在下拉选项里
        assertThat(boss.put(PACKAGES + "/1", body("menuIds", List.of(1001))).status()).isEqualTo(403);
        assertThat(boss.put(PACKAGES + "/1", body("status", 1)).status()).isEqualTo(403);
        assertThat(boss.delete(PACKAGES + "/1").status()).isEqualTo(403);
        assertThat(packageMenus(1)).hasSizeGreaterThan(40);
        assertThat(ids(boss.get(PACKAGES + "/options"), "data")).doesNotContain(1L).contains(pkg);

        // 停用:不能再分配,不影响已使用的租户
        assertThat(boss.put(PACKAGES + "/" + pkg, body("status", 1)).status()).isEqualTo(200);
        assertThat(ids(boss.get(PACKAGES + "/options"), "data")).doesNotContain(pkg);
        assertThat(adminOf(used).get("/api/v1/auth/me").status()).as("已使用该套餐的租户不受影响").isEqualTo(200);
    }

    @Test
    void anUnusedPackageCanBeDeletedAndItsMenuRowsGoWithIt() {
        TestHttp boss = platform("boss");
        long pkg = createPackage(boss, "pkg-del", 1001, 1003);
        assertThat(packageMenus(pkg)).hasSize(2);
        assertThat(boss.delete(PACKAGES + "/" + pkg).status()).isEqualTo(200);
        assertThat(packageMenus(pkg)).isEmpty();
        assertThat(boss.get(PACKAGES + "/" + pkg).status()).isEqualTo(404);
        assertThat(createPackage(boss, "pkg-del", 1001)).as("逻辑删除后名称可复用").isNotEqualTo(pkg);
    }

    @Test
    void packageMenuOptionsExcludePlatformOnlyFeatures() {
        TestHttp boss = platform("boss");
        List<Long> options = ids(boss.get(PACKAGES + "/menu-options"), "data");
        assertThat(options).contains(1001L, 1101L, 1004L, 2001L);
        assertThat(options).doesNotContain(1006L, 1007L, 1008L, 1009L, 1601L, 1701L, 1801L);
    }

    // ------------------------------------------------------------------ 租户状态

    @Test
    void disablingExpiringOrDeletingATenantEndsItsOnlineSessionsAndBlocksLogin() {
        TestHttp boss = platform("boss");
        long pkg = createPackage(boss, "pkg-state", 1001, 1003);
        NewTenant tenant = createTenant(boss, "tnt_st", pkg);
        TestHttp admin = adminOf(tenant);
        assertThat(admin.get("/api/v1/system/depts").status()).isEqualTo(200);

        assertThat(boss.put(TENANTS + "/" + tenant.id() + "/status", body("status", 1)).status()).isEqualTo(200);
        assertThat(admin.get("/api/v1/system/depts").status()).as("停用后在线用户的下一次请求即被结束会话").isEqualTo(401);
        TestHttp.Response blocked = tryLogin(tenant.code(), tenant.admin(), tenant.password());
        assertThat(blocked.status()).isEqualTo(401);
        assertThat(blocked.code()).as("与密码错误不可区分").isEqualTo(2002);

        assertThat(boss.put(TENANTS + "/" + tenant.id() + "/status", body("status", 0)).status()).isEqualTo(200);
        TestHttp back = adminOf(tenant);
        assertThat(back.get("/api/v1/system/depts").status()).isEqualTo(200);

        // 到期:设置一个过去的时间,等价于立刻过期
        assertThat(boss.put(TENANTS + "/" + tenant.id(), updateBody("n", pkg, 0, PAST)).status()).isEqualTo(200);
        assertThat(back.get("/api/v1/system/depts").status()).isEqualTo(401);
        assertThat(tryLogin(tenant.code(), tenant.admin(), tenant.password()).code()).isEqualTo(2002);
        assertThat(boss.put(TENANTS + "/" + tenant.id(), updateBody("n", pkg, 0, null)).status()).as("清空到期时间 = 永久有效").isEqualTo(200);
        assertThat(row("SELECT expire_at FROM sys_tenant WHERE id = ?", tenant.id()).get("expire_at")).isNull();
        TestHttp again = adminOf(tenant);
        assertThat(again.get("/api/v1/system/depts").status()).isEqualTo(200);

        // 删除:逻辑删除,会话结束,编码可复用,旧数据保留但不会被新租户看到
        assertThat(boss.delete(TENANTS + "/" + tenant.id()).status()).isEqualTo(200);
        assertThat(again.get("/api/v1/system/depts").status()).isEqualTo(401);
        assertThat(tryLogin(tenant.code(), tenant.admin(), tenant.password()).code()).isEqualTo(2002);
        assertThat(boss.get(TENANTS + "/" + tenant.id()).status()).isEqualTo(404);
        assertThat(count("SELECT COUNT(*) FROM sys_user WHERE tenant_id = ?", tenant.id())).as("旧数据保留").isEqualTo(1);

        NewTenant reborn = createTenant(boss, tenant.code(), pkg);
        assertThat(reborn.id()).isNotEqualTo(tenant.id());
        assertThat(adminOf(reborn).get("/api/v1/system/depts").status()).isEqualTo(200);
    }

    @Test
    void thePlatformTenantCannotBeDisabledExpiredDeletedOrMovedToAnotherPackage() {
        TestHttp boss = platform("boss");
        long other = createPackage(boss, "pkg-platform-try", 1001);
        String url = TENANTS + "/1";

        assertThat(boss.put(url + "/status", body("status", 1)).status()).isEqualTo(403);
        assertThat(boss.delete(url).status()).isEqualTo(403);
        assertThat(boss.put(url, updateBody("平台", other, 0, null)).status()).isEqualTo(403);
        assertThat(boss.put(url, updateBody("平台", 1, 1, null)).status()).isEqualTo(403);
        assertThat(boss.put(url, updateBody("平台", 1, 0, "2099-01-01T00:00:00")).status()).isEqualTo(403);
        assertThat(boss.put(url, updateBody("平台", 1, 0, null, "remark", "平台租户")).status()).as("基本信息可以改").isEqualTo(200);
        assertThat(row("SELECT status, package_id FROM sys_tenant WHERE id = 1")).containsEntry("package_id", 1L);
        assertThat(boss.get("/api/v1/auth/me").status()).isEqualTo(200);
    }

    @Test
    void listFiltersByKeywordStatusAndPackage() {
        TestHttp boss = platform("boss");
        long pkg = createPackage(boss, "pkg-list", 1001);
        NewTenant a = createTenant(boss, "tnt_list_a", pkg);
        createTenant(boss, "tnt_list_b", pkg);
        assertThat(boss.put(TENANTS + "/" + a.id() + "/status", body("status", 1)).status()).isEqualTo(200);

        assertThat(boss.get(TENANTS + "?keyword=tnt_list").json().path("data").path("total").asInt()).isEqualTo(2);
        assertThat(boss.get(TENANTS + "?keyword=tnt_list&status=1").json().path("data").path("total").asInt()).isEqualTo(1);
        assertThat(boss.get(TENANTS + "?packageId=" + pkg).json().path("data").path("total").asInt()).isEqualTo(2);
        assertThat(boss.get(TENANTS + "?keyword=tnt%25list").json().path("data").path("total").asInt()).as("通配符被转义").isZero();
        assertThat(boss.get(TENANTS + "?size=1").json().path("data").path("records")).hasSize(1);
        assertThat(boss.get(TENANTS + "?keyword=platform").json().path("data").path("records").get(0).path("platform").asBoolean()).isTrue();
    }

    // ------------------------------------------------------------------ 平台专属

    @Test
    void nobodyOutsideThePlatformTenantCanUseTenantPackageOrMenuManagementEvenWithThePermission() {
        // 正常情况下普通租户的套餐不含这些权限点;这里模拟套餐被错误配置(直接改库),服务层仍然拒绝
        long[] platformOnly = {1006, 1007, 1008, 1601, 1603, 1701, 1702, 1801};
        try {
            for (long menu : platformOnly) {
                jdbc.update("INSERT INTO sys_package_menu (package_id, menu_id) VALUES (900, ?)", menu);
            }
            long role = role(10, "t10_platform_try", 1, platformOnly);
            insertUser("t10mgr", 10, 8201, role);
            TestHttp t10 = loginAs("t10", "t10mgr");

            assertThat(t10.get(TENANTS).status()).isEqualTo(403);
            assertThat(t10.get(TENANTS).json().path("message").asText()).contains("平台管理员");
            assertThat(t10.post(TENANTS, body("code", "tnt_evil", "name", "x", "packageId", 900, "adminUsername", "evil")).status()).isEqualTo(403);
            assertThat(t10.put(TENANTS + "/10/status", body("status", 1)).status()).isEqualTo(403);
            assertThat(t10.get(PACKAGES).status()).isEqualTo(403);
            assertThat(t10.get(PACKAGES + "/options").status()).isEqualTo(403);
            assertThat(t10.get(MENUS).status()).isEqualTo(403);
            assertThat(t10.post(MENUS, body("parentId", 0, "name", "x", "type", 3, "permission", "evil:x:y")).status()).isEqualTo(403);
            assertThat(t10.delete(MENUS + "/1001").status()).isEqualTo(403);
            assertThat(count("SELECT COUNT(*) FROM sys_tenant WHERE code = 'tnt_evil'")).isZero();
        } finally {
            jdbc.update("DELETE FROM sys_package_menu WHERE package_id = 900 AND menu_id IN (1006, 1007, 1008, 1601, 1603, 1701, 1702, 1801)");
            jdbc.update("DELETE FROM sys_user_role WHERE tenant_id = 10 AND user_id = (SELECT id FROM sys_user WHERE tenant_id = 10 AND username = 't10mgr')");
            jdbc.update("DELETE FROM sys_user WHERE tenant_id = 10 AND username = 't10mgr'");
            jdbc.update("DELETE FROM sys_role_menu WHERE tenant_id = 10 AND role_id IN (SELECT id FROM sys_role WHERE tenant_id = 10 AND code = 't10_platform_try')");
            jdbc.update("DELETE FROM sys_role WHERE tenant_id = 10 AND code = 't10_platform_try'");
        }
    }

    // ------------------------------------------------------------------ 菜单

    @Test
    void menuCreationEnforcesShapeParentAndPermissionRules() {
        TestHttp boss = platform("boss");
        long dir = createMenu(boss, 0, "MdirOne", 1, null);
        long menu = createMenu(boss, dir, "MmenuOne", 2, "mtest:one:list");
        createMenu(boss, menu, "MbtnOne", 3, "mtest:one:create");

        assertThat(boss.post(MENUS, body("parentId", 0, "name", "x", "type", 1, "permission", "mtest:dir:x", "path", "/x")).status())
                .as("目录不能有权限标识").isEqualTo(400);
        assertThat(boss.post(MENUS, body("parentId", 0, "name", "x", "type", 2, "path", "/x")).status()).as("菜单必须有权限标识").isEqualTo(400);
        assertThat(boss.post(MENUS, body("parentId", 0, "name", "x", "type", 2, "permission", "mtest:nopath:list")).status())
                .as("菜单必须有路由").isEqualTo(400);
        assertThat(boss.post(MENUS, body("parentId", 0, "name", "x", "type", 3, "permission", "mtest:root:btn")).status())
                .as("按钮不能在根下").isEqualTo(400);
        assertThat(boss.post(MENUS, body("parentId", dir, "name", "x", "type", 3, "permission", "mtest:dirbtn:btn")).status())
                .as("按钮必须挂在菜单下").isEqualTo(400);
        assertThat(boss.post(MENUS, body("parentId", menu, "name", "x", "type", 2, "permission", "mtest:sub:list", "path", "/s")).status())
                .as("菜单不能挂在菜单下").isEqualTo(400);
        assertThat(boss.post(MENUS, body("parentId", 987654321L, "name", "x", "type", 2, "permission", "mtest:ghost:list", "path", "/g")).status())
                .as("上级不存在").isEqualTo(400);
        assertThat(boss.post(MENUS, body("parentId", menu, "name", "x", "type", 3, "permission", "mtest:one:create")).status())
                .as("权限标识全局唯一").isEqualTo(409);
        assertThat(boss.post(MENUS, body("parentId", menu, "name", "x", "type", 3, "permission", "Bad Permission")).code()).isEqualTo(1000);
        assertThat(boss.post(MENUS, body("parentId", menu, "name", "x", "type", 3, "permission", "mtest:path:btn", "path", "/nope")).status())
                .as("按钮不能有路由").isEqualTo(400);
        assertThat(boss.post(MENUS, body("parentId", 0, "name", "x", "type", 4, "permission", "mtest:t:x")).code()).isEqualTo(1000);
    }

    @Test
    void aNewMenuJoinsThePlatformPackageAndBuiltInRoleAndOnlineAdminsSeeItImmediately() {
        TestHttp boss = platform("boss");
        TestHttp live = platform("boss");
        assertThat(live.get("/api/v1/auth/me").json().path("data").path("permissions").toString()).doesNotContain("mtest:new:list");

        long menu = createMenu(boss, 0, "MnewOne", 2, "mtest:new:list");
        assertThat(packageMenus(1)).as("平台内置套餐始终等于全部菜单").contains(menu);
        assertThat(roleMenus(1, "tenant_admin")).as("平台内置管理员角色随之同步").contains(menu);
        assertThat(count("SELECT COUNT(*) FROM sys_package_menu WHERE menu_id = ? AND package_id <> 1", menu)).as("普通套餐不会自动获得").isZero();

        TestHttp.Response me = live.get("/api/v1/auth/me");
        assertThat(refreshed(me)).as("在线的平台管理员无需重新登录").isTrue();
        assertThat(me.json().path("data").path("permissions").toString()).contains("mtest:new:list");

        var detail = boss.get(MENUS + "/" + menu).json().path("data");
        assertThat(detail.path("visible").asInt()).as("默认显示").isEqualTo(1);
        assertThat(detail.path("keepAlive").asInt()).isEqualTo(1);
        assertThat(detail.path("status").asInt()).isZero();
        assertThat(detail.path("seed").asBoolean()).isFalse();
    }

    @Test
    void disablingAMenuRevokesItFromEveryOnlineHolderAndEnablingRestoresIt() {
        TestHttp boss = platform("boss");
        long menu = createMenu(boss, 0, "MliveOne", 2, "mtest:live:list");
        long role = role(1, "mtest_live_role", 4, menu);
        insertUser("mtest_live", 1, DEPT_ROOT, role);
        TestHttp live = loginAs("platform", "mtest_live");
        assertThat(live.get("/api/v1/auth/me").json().path("data").path("permissions").toString()).contains("mtest:live:list");

        assertThat(boss.put(MENUS + "/" + menu, body("status", 1)).status()).isEqualTo(200);
        TestHttp.Response off = live.get("/api/v1/auth/me");
        assertThat(refreshed(off)).as("菜单变更推进全局版本,所有在线用户重载").isTrue();
        assertThat(off.json().path("data").path("permissions").toString()).doesNotContain("mtest:live:list");
        assertThat(boss.post(PACKAGES, body("name", "pkg-disabled-menu", "menuIds", List.of(menu))).status())
                .as("已停用的菜单不能加入套餐").isEqualTo(400);

        assertThat(boss.put(MENUS + "/" + menu, body("status", 0, "name", "改名后")).status()).isEqualTo(200);
        assertThat(live.get("/api/v1/auth/me").json().path("data").path("permissions").toString()).contains("mtest:live:list");
        assertThat(boss.get(MENUS + "/" + menu).json().path("data").path("name").asText()).isEqualTo("改名后");
    }

    @Test
    void permissionTypeAndParentAreImmutableAndSeedMenusAreProtected() {
        TestHttp boss = platform("boss");
        long dir = createMenu(boss, 0, "MimmDir", 1, null);
        long menu = createMenu(boss, dir, "MimmMenu", 2, "mtest:imm:list");

        TestHttp.Response r = boss.put(MENUS + "/" + menu, body("permission", "mtest:changed:list", "type", 1, "parentId", 0, "name", "不变"));
        assertThat(r.status()).isEqualTo(200);
        var row = row("SELECT permission, type, parent_id FROM sys_menu WHERE id = ?", menu);
        assertThat(row.get("permission")).isEqualTo("mtest:imm:list");
        assertThat(((Number) row.get("type")).intValue()).isEqualTo(2);
        assertThat(((Number) row.get("parent_id")).longValue()).isEqualTo(dir);

        assertThat(boss.delete(MENUS + "/" + dir).status()).as("有子菜单").isEqualTo(409);
        assertThat(boss.delete(MENUS + "/1001").status()).as("内置菜单不能删除").isEqualTo(403);
        assertThat(boss.put(MENUS + "/1006", body("status", 1)).status()).as("管理菜单自身的权限点不能停用").isEqualTo(403);
        assertThat(boss.put(MENUS + "/1601", body("status", 1)).status()).isEqualTo(403);
        assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE id IN (1006, 1601) AND status = 0")).isEqualTo(2);
        assertThat(boss.put(MENUS + "/987654321", body("name", "x")).status()).isEqualTo(404);
    }

    @Test
    void deletingAMenuRemovesItFromPackagesAndEveryTenantsRolesAndReloadsOnlineUsers() {
        TestHttp boss = platform("boss");
        long menu = createMenu(boss, 0, "MdelOne", 2, "mtest:del:list");
        long pkg = createPackage(boss, "pkg-menu-del", 1001, menu);
        NewTenant tenant = createTenant(boss, "tnt_md", pkg);
        TestHttp admin = adminOf(tenant);
        assertThat(roleMenus(tenant.id(), "tenant_admin")).contains(menu);
        assertThat(admin.get("/api/v1/auth/me").json().path("data").path("permissions").toString()).contains("mtest:del:list");

        assertThat(boss.delete(MENUS + "/" + menu).status()).isEqualTo(200);
        assertThat(count("SELECT COUNT(*) FROM sys_package_menu WHERE menu_id = ?", menu)).isZero();
        assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE menu_id = ?", menu)).as("所有租户的角色授权一并清理").isZero();
        assertThat(boss.get(MENUS + "/" + menu).status()).isEqualTo(404);
        TestHttp.Response me = admin.get("/api/v1/auth/me");
        assertThat(refreshed(me)).isTrue();
        assertThat(me.json().path("data").path("permissions").toString()).doesNotContain("mtest:del:list");
        assertThat(createMenu(boss, 0, "MdelTwo", 2, "mtest:del:list")).as("逻辑删除后权限标识可复用").isNotEqualTo(menu);
    }

    @Test
    void menuListIncludesDisabledMenusAndMarksSeedOnes() {
        TestHttp boss = platform("boss");
        TestHttp.Response list = boss.get(MENUS);
        assertThat(list.status()).isEqualTo(200);
        assertThat(ids(list, "data")).contains(1000L, 1001L, 1101L);
        list.json().path("data").forEach(node -> {
            if (node.path("id").asLong() == 1001L) {
                assertThat(node.path("seed").asBoolean()).isTrue();
            }
        });
    }

    // ------------------------------------------------------------------ 到期扫描

    @Test
    void sweepingExpiredTenantsEndsTheirOnlineSessionsExactlyOnce() throws Exception {
        TestHttp boss = platform("boss");
        long pkg = createPackage(boss, "pkg-sweep", 1001, 1003);
        NewTenant tenant = createTenant(boss, "tnt_sw", pkg);
        TestHttp admin = adminOf(tenant);
        assertThat(admin.get("/api/v1/system/depts").status()).isEqualTo(200);

        // 直接改库:没有任何"到期事件",等价于时间自然流逝
        jdbc.update("UPDATE sys_tenant SET expire_at = DATE_ADD(UTC_TIMESTAMP(3), INTERVAL 1 SECOND) WHERE id = ?", tenant.id());
        Thread.sleep(1500);
        assertThat(admin.get("/api/v1/system/depts").status()).as("过期本身不会踢人:这正是需要扫描的原因").isEqualTo(200);

        assertThat(sweeper.sweep()).isGreaterThanOrEqualTo(1);
        assertThat(admin.get("/api/v1/system/depts").status()).as("扫描推进租户版本,会话在下一次请求被结束").isEqualTo(401);
        assertThat(tryLogin(tenant.code(), tenant.admin(), tenant.password()).code()).isEqualTo(2002);
        assertThat(sweeper.sweep()).as("同一次到期只推进一次").isZero();

        // 续期后再次到期是新的一次到期,会再次推进
        jdbc.update("UPDATE sys_tenant SET expire_at = NULL WHERE id = ?", tenant.id());
        TestHttp renewed = adminOf(tenant);
        assertThat(renewed.get("/api/v1/system/depts").status()).isEqualTo(200);
        jdbc.update("UPDATE sys_tenant SET expire_at = DATE_SUB(UTC_TIMESTAMP(3), INTERVAL 1 MINUTE) WHERE id = ?", tenant.id());
        assertThat(sweeper.sweep()).isGreaterThanOrEqualTo(1);
        assertThat(renewed.get("/api/v1/system/depts").status()).isEqualTo(401);
    }

    @Test
    void sweepingIgnoresTenantsThatExpiredLongAgoAndNeverTouchesThePlatformTenant() {
        TestHttp boss = platform("boss");
        long pkg = createPackage(boss, "pkg-sweep-skip", 1001);
        NewTenant old = createTenant(boss, "tnt_sw_old", pkg);
        TestHttp admin = adminOf(old);
        jdbc.update("UPDATE sys_tenant SET expire_at = DATE_SUB(UTC_TIMESTAMP(3), INTERVAL 30 DAY) WHERE id = ?", old.id());

        sweeper.sweep();
        assertThat(admin.get("/api/v1/system/users").status()).as("早已过期(超出回看窗口)的不再处理:登录处已拒绝,在线会话早已超时").isEqualTo(200);
        assertThat(boss.get("/api/v1/auth/me").status()).as("平台租户永不过期").isEqualTo(200);
    }

    // ------------------------------------------------------------------ 租户管理员找回

    private String adminResetUrl(long tenantId) {
        return TENANTS + "/" + tenantId + "/reset-admin-password";
    }

    private String lastAuditChanges(String action, long bizId) {
        return jdbc.queryForObject("SELECT changes FROM sys_audit_log WHERE biz_type = 'tenant' AND biz_id = ? AND action = ? ORDER BY id DESC LIMIT 1",
                String.class, bizId, action);
    }

    @Test
    void platformCanResetATenantAdminPasswordAndEveryOfItsSessionsEnds() throws Exception {
        TestHttp boss = platform("boss");
        long pkg = createPackage(boss, "pkg-recover", 1001, 1003);
        NewTenant tenant = createTenant(boss, "tnt_rc", pkg);
        TestHttp first = adminOf(tenant);
        TestHttp second = adminOf(tenant);

        TestHttp.Response admins = boss.get(TENANTS + "/" + tenant.id() + "/admins");
        assertThat(admins.status()).as(admins.body()).isEqualTo(200);
        assertThat(texts(admins, "data", "username")).containsExactly(tenant.admin());

        assertThat(boss.post(adminResetUrl(tenant.id()), body("reason", "")).code()).as("原因必填").isEqualTo(1000);
        assertThat(first.get("/api/v1/system/depts").status()).as("校验失败不影响账号").isEqualTo(200);

        String reason = "管理员离职,密码遗失(工单 RC-1234)";
        TestHttp.Response reset = boss.post(adminResetUrl(tenant.id()), body("reason", reason));
        assertThat(reset.status()).as(reset.body()).isEqualTo(200);
        String generated = reset.json().path("data").path("generatedPassword").asText();
        assertThat(generated).hasSizeGreaterThanOrEqualTo(12);

        assertThat(first.get("/api/v1/system/depts").status()).as("所有会话立即结束").isEqualTo(401);
        assertThat(second.get("/api/v1/system/depts").status()).isEqualTo(401);
        assertThat(tryLogin(tenant.code(), tenant.admin(), tenant.password()).code()).as("旧密码失效").isEqualTo(2002);
        TestHttp back = loginAs(tenant.code(), tenant.admin(), generated);
        assertThat(back.get("/api/v1/auth/me").json().path("data").path("mustChangePassword").asBoolean())
                .as("新密码必须在首次登录时修改").isTrue();

        // 审计:谁(操作者)、对哪个租户的哪个账号、因为什么;密码只记"已变更"
        var row = row("SELECT username, tenant_id, result_code FROM sys_audit_log WHERE biz_type = 'tenant' AND biz_id = ? AND action = '重置租户管理员密码' ORDER BY id DESC LIMIT 1",
                tenant.id());
        assertThat(row).containsEntry("username", "boss");
        assertThat(((Number) row.get("result_code")).intValue()).isZero();
        var changes = new java.util.LinkedHashMap<String, com.fasterxml.jackson.databind.JsonNode>();
        JSON.readTree(lastAuditChanges("重置租户管理员密码", tenant.id())).forEach(n -> changes.put(n.path("field").asText(), n));
        assertThat(changes.keySet()).containsExactlyInAnyOrder("tenant", "admin", "reason", "password");
        assertThat(changes.get("tenant").path("new").asText()).isEqualTo(tenant.code());
        assertThat(changes.get("admin").path("new").asText()).isEqualTo(tenant.admin());
        assertThat(changes.get("reason").path("new").asText()).isEqualTo(reason);
        assertThat(changes.get("password").path("level").asText()).isEqualTo("RESTRICTED");
        assertThat(changes.get("password").path("new").isNull()).isTrue();
        assertThat(count("""
                SELECT COUNT(*) FROM sys_audit_log
                 WHERE CONCAT_WS('|', changes, request_params, error_message, request_uri, biz_id) LIKE CONCAT('%', ?, '%')
                """, generated)).as("新密码不入审计").isZero();
    }

    @Test
    void anExplicitPasswordIsCheckedAgainstThePolicyAndNeverEchoed() {
        TestHttp boss = platform("boss");
        NewTenant tenant = createTenant(boss, "tnt_rc_pw", createPackage(boss, "pkg-recover-pw", 1001));

        assertThat(boss.post(adminResetUrl(tenant.id()), body("reason", "测试弱密码", "newPassword", "123456")).status())
                .as("弱密码被拒绝").isEqualTo(400);
        assertThat(tryLogin(tenant.code(), tenant.admin(), tenant.password()).status()).as("失败的重置不改动账号").isEqualTo(200);

        String chosen = "Chosen-Passw0rd-77";
        TestHttp.Response reset = boss.post(adminResetUrl(tenant.id()), body("reason", "测试指定密码", "newPassword", chosen));
        assertThat(reset.status()).as(reset.body()).isEqualTo(200);
        assertThat(reset.body()).doesNotContain(chosen);
        assertThat(reset.json().path("data").path("generatedPassword").isMissingNode()
                || reset.json().path("data").path("generatedPassword").isNull()).isTrue();
        assertThat(tryLogin(tenant.code(), tenant.admin(), chosen).status()).isEqualTo(200);
    }

    @Test
    void onlyBuiltInAdminsOfAnotherTenantCanBeResetAndOnlyWhenEnabled() {
        TestHttp boss = platform("boss");
        long pkg = createPackage(boss, "pkg-recover-guard", 1001);
        NewTenant tenant = createTenant(boss, "tnt_rc_g1", pkg);
        NewTenant other = createTenant(boss, "tnt_rc_g2", pkg);
        long rootDept = jdbc.queryForObject("SELECT id FROM sys_dept WHERE tenant_id = ? AND parent_id = 0", Long.class, tenant.id());
        long ordinary = insertUser("rc_ordinary", tenant.id(), rootDept);
        long otherAdmin = userId(other.admin(), other.id());
        String hashBefore = jdbc.queryForObject("SELECT password FROM sys_user WHERE id = ?", String.class, ordinary);

        assertThat(boss.post(adminResetUrl(tenant.id()), body("userId", ordinary, "reason", "越权尝试一")).status())
                .as("普通账号不在重置范围内").isEqualTo(404);
        assertThat(boss.post(adminResetUrl(tenant.id()), body("userId", otherAdmin, "reason", "越权尝试二")).status())
                .as("别的租户的管理员也不行").isEqualTo(404);
        assertThat(boss.post(adminResetUrl(tenant.id()), body("userId", userId("t10admin", 10), "reason", "越权尝试三")).status()).isEqualTo(404);
        assertThat(jdbc.queryForObject("SELECT password FROM sys_user WHERE id = ?", String.class, ordinary)).isEqualTo(hashBefore);

        jdbc.update("UPDATE sys_user SET status = 1 WHERE id = ?", userId(tenant.admin(), tenant.id()));
        assertThat(boss.post(adminResetUrl(tenant.id()), body("reason", "管理员已停用")).status())
                .as("不能借重置密码绕过停用").isEqualTo(409);
        assertThat(boss.get("/api/v1/auth/me").status()).isEqualTo(200);
    }

    @Test
    void whenSeveralAdminsExistTheTargetMustBeNamed() {
        TestHttp boss = platform("boss");
        NewTenant tenant = createTenant(boss, "tnt_rc_m", createPackage(boss, "pkg-recover-multi", 1001));
        long rootDept = jdbc.queryForObject("SELECT id FROM sys_dept WHERE tenant_id = ? AND parent_id = 0", Long.class, tenant.id());
        long builtin = jdbc.queryForObject("SELECT id FROM sys_role WHERE tenant_id = ? AND code = 'tenant_admin'", Long.class, tenant.id());
        long second = insertUser("rc_second", tenant.id(), rootDept, builtin);

        assertThat(texts(boss.get(TENANTS + "/" + tenant.id() + "/admins"), "data", "username")).containsExactlyInAnyOrder(tenant.admin(), "rc_second");
        assertThat(boss.post(adminResetUrl(tenant.id()), body("reason", "没有指定账号")).status()).isEqualTo(400);
        assertThat(boss.post(adminResetUrl(tenant.id()), body("userId", second, "reason", "指定第二个管理员")).status()).isEqualTo(200);
        assertThat(tryLogin(tenant.code(), tenant.admin(), tenant.password()).status()).as("另一个管理员不受影响").isEqualTo(200);
    }

    @Test
    void theResetEndpointsAreForThePlatformOnlyAndNeverForThePlatformTenantItself() {
        TestHttp boss = platform("boss");
        assertThat(boss.get(TENANTS + "/1/admins").status()).as("平台租户的账号走用户管理").isEqualTo(403);
        assertThat(boss.post(adminResetUrl(1), body("reason", "尝试重置平台")).status()).isEqualTo(403);
        assertThat(boss.get(TENANTS + "/987654321/admins").status()).isEqualTo(404);
        assertThat(boss.post(adminResetUrl(987654321L), body("reason", "不存在的租户")).status()).isEqualTo(404);

        TestHttp limitedUser = platform("limited");
        assertThat(limitedUser.get(TENANTS + "/10/admins").status()).as("没有权限点").isEqualTo(403);
        assertThat(limitedUser.post(adminResetUrl(10), body("reason", "没有权限点的人")).status()).isEqualTo(403);

        // 即使普通租户的套餐被错误配置、用户拿到了权限点,服务层仍然拒绝
        try {
            jdbc.update("INSERT INTO sys_package_menu (package_id, menu_id) VALUES (900, 1704)");
            long role = role(10, "t10_reset_try", 1, 1704);
            insertUser("t10reset", 10, 8201, role);
            TestHttp t10 = loginAs("t10", "t10reset");
            assertThat(t10.get(TENANTS + "/10/admins").status()).isEqualTo(403);
            assertThat(t10.post(adminResetUrl(10), body("reason", "普通租户尝试")).status()).isEqualTo(403);
        } finally {
            jdbc.update("DELETE FROM sys_package_menu WHERE package_id = 900 AND menu_id = 1704");
            jdbc.update("DELETE FROM sys_user_role WHERE tenant_id = 10 AND user_id = (SELECT id FROM sys_user WHERE tenant_id = 10 AND username = 't10reset')");
            jdbc.update("DELETE FROM sys_user WHERE tenant_id = 10 AND username = 't10reset'");
            jdbc.update("DELETE FROM sys_role_menu WHERE tenant_id = 10 AND role_id IN (SELECT id FROM sys_role WHERE tenant_id = 10 AND code = 't10_reset_try')");
            jdbc.update("DELETE FROM sys_role WHERE tenant_id = 10 AND code = 't10_reset_try'");
        }
    }

    @Test
    void thePermissionCannotBePutIntoAnOrdinaryPackage() {
        TestHttp boss = platform("boss");
        assertThat(boss.post(PACKAGES, body("name", "pkg-with-reset", "menuIds", List.of(1001, 1704))).status()).isEqualTo(400);
        assertThat(ids(boss.get(PACKAGES + "/menu-options"), "data")).doesNotContain(1704L);
    }

    // ------------------------------------------------------------------ 动态菜单(导航树)

    private static void collect(com.fasterxml.jackson.databind.JsonNode nodes, List<Long> ids, List<Integer> types) {
        nodes.forEach(n -> {
            ids.add(n.path("id").asLong());
            types.add(n.path("type").asInt());
            collect(n.path("children"), ids, types);
        });
    }

    private static com.fasterxml.jackson.databind.JsonNode find(com.fasterxml.jackson.databind.JsonNode nodes, long id) {
        for (var n : nodes) {
            if (n.path("id").asLong() == id) {
                return n;
            }
            var hit = find(n.path("children"), id);
            if (hit != null) {
                return hit;
            }
        }
        return null;
    }

    private com.fasterxml.jackson.databind.JsonNode navOf(TestHttp http) {
        TestHttp.Response me = http.get("/api/v1/auth/me");
        assertThat(me.status()).isEqualTo(200);
        return me.json().path("data").path("menus");
    }

    @Test
    void meCarriesTheNavTreeOfDirectoriesAndMenusTheUserCanReach() {
        TestHttp boss = platform("boss");
        var nav = navOf(boss);
        List<Long> ids = new java.util.ArrayList<>();
        List<Integer> types = new java.util.ArrayList<>();
        collect(nav, ids, types);
        assertThat(ids).contains(1000L, 1001L, 1003L, 1007L, 2000L, 2001L, 2002L);
        assertThat(types).as("按钮不进入导航树").containsOnly(1, 2);
        var users = find(nav, 1001);
        assertThat(users.path("path").asText()).isEqualTo("/system/users");
        assertThat(users.path("component").asText()).isEqualTo("system/user/index");
        assertThat(users.path("permission").asText()).isEqualTo("system:user:list");
        assertThat(users.path("parentId").asLong()).isEqualTo(1000L);
        assertThat(find(nav, 1000).path("children").get(0).path("id").asLong()).as("同级按 sort 排序").isEqualTo(1001L);

        // 普通租户:套餐只含用户管理、部门管理 => 只有这两项(以及它们的目录)
        long pkg = createPackage(boss, "pkg-nav", 1001, 1101, 1003);
        NewTenant tenant = createTenant(boss, "tnt_nav", pkg);
        var tenantNav = navOf(adminOf(tenant));
        List<Long> tenantIds = new java.util.ArrayList<>();
        collect(tenantNav, tenantIds, new java.util.ArrayList<>());
        assertThat(tenantIds).containsExactlyInAnyOrder(1000L, 1001L, 1003L);
        assertThat(tenantNav).as("没有可达菜单的目录不出现").hasSize(1);
    }

    @Test
    void navFollowsMenuEditsOfOnlineUsersWithoutRelogin() {
        TestHttp boss = platform("boss");
        long dir = createMenu(boss, 0, "NavDir", 1, null);
        long menu = createMenu(boss, dir, "NavMenu", 2, "mtest:nav:list");
        TestHttp live = platform("boss");
        assertThat(find(navOf(live), menu).path("visible").asBoolean()).isTrue();

        assertThat(boss.put(MENUS + "/" + menu, body("visible", 0, "name", "导航改名")).status()).isEqualTo(200);
        TestHttp.Response renamed = live.get("/api/v1/auth/me");
        assertThat(refreshed(renamed)).as("显示信息变化也会让在线用户重载").isTrue();
        var node = find(renamed.json().path("data").path("menus"), menu);
        assertThat(node.path("name").asText()).isEqualTo("导航改名");
        assertThat(node.path("visible").asBoolean()).as("隐藏的菜单仍有路由,只是不进侧栏").isFalse();

        assertThat(boss.put(MENUS + "/" + dir, body("status", 1)).status()).isEqualTo(200);
        TestHttp.Response off = live.get("/api/v1/auth/me");
        assertThat(find(off.json().path("data").path("menus"), menu)).as("目录停用,其下菜单一起从导航中隐藏").isNull();
        assertThat(off.json().path("data").path("permissions").toString()).as("接口权限不受导航影响").contains("mtest:nav:list");

        assertThat(boss.put(MENUS + "/" + dir, body("status", 0)).status()).isEqualTo(200);
        assertThat(find(navOf(live), menu)).isNotNull();
        assertThat(boss.delete(MENUS + "/" + menu).status()).isEqualTo(200);
        assertThat(find(navOf(live), menu)).isNull();
        assertThat(find(navOf(live), dir)).as("没有可达菜单的目录不出现").isNull();
    }

    @Test
    void menuRoutePathsAreUniqueAndCannotShadowBuiltInPages() {
        TestHttp boss = platform("boss");
        long menu = createMenu(boss, 0, "NavPathA", 2, "mtest:pa:list");
        String taken = "/t/navpatha";
        assertThat(boss.post(MENUS, body("parentId", 0, "name", "x", "type", 2, "permission", "mtest:pb:list", "path", taken)).status())
                .as("两个菜单不能共用路由路径").isEqualTo(409);
        for (String reserved : List.of("/login", "/dashboard", "/change-password", "/403", "/")) {
            assertThat(boss.post(MENUS, body("parentId", 0, "name", "x", "type", 2, "permission", "mtest:pc:list", "path", reserved)).status())
                    .as(reserved).isEqualTo(400);
        }
        assertThat(boss.put(MENUS + "/" + menu, body("path", "/system/users")).status()).as("已被用户管理占用").isEqualTo(409);
        assertThat(boss.put(MENUS + "/" + menu, body("path", taken)).status()).as("改回自己的路径不算冲突").isEqualTo(200);
        assertThat(boss.put(MENUS + "/" + menu, body("path", "/t/navpathb")).status()).isEqualTo(200);
        assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE id = ? AND path = '/t/navpathb'", menu)).isEqualTo(1);
    }
}
