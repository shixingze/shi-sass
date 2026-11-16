package com.shi.saas.server;

import com.shi.saas.framework.datascope.DataScopeBypass;
import com.shi.saas.framework.security.AuthorizationLoader;
import com.shi.saas.framework.security.DataScopeGrant;
import com.shi.saas.framework.tenant.TenantContext;
import com.shi.saas.module.system.entity.SysDept;
import com.shi.saas.module.system.mapper.SysDeptMapper;
import com.shi.saas.module.system.service.RbacAuthorizationLoader;
import com.shi.saas.test.EndpointSecurityVerifier;
import com.shi.saas.test.MySqlTestDatabase;
import com.shi.saas.test.RedisTestSupport;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

import static com.shi.saas.server.TestHttp.login;
import static com.shi.saas.test.ShiTestSecurity.asUser;
import static org.assertj.core.api.Assertions.assertThat;
import static com.shi.saas.test.ShiTestSecurity.withCsrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 权限的端到端验证:
 * 功能权限 = 角色菜单 ∩ 套餐菜单;数据权限(并集、fail closed、IDOR);接口授权矩阵;
 * 以及"每个 /api 接口都必须声明权限"的静态检查。使用独立新库,夹具数据不影响其他测试类。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "shi.security.session.cookie-secure=false"})
@AutoConfigureMockMvc
class PermissionTest {

    private static final long T10 = 10L;
    private static final long T11 = 11L;
    private static final String PASSWORD = "Str0ng-Passw0rd";
    private static final AtomicBoolean SEEDED = new AtomicBoolean(false);

    // 租户 10 的部门树:201 ── 202 ── 203,以及另一个顶级部门 204
    private static final long D201 = 201L, D202 = 202L, D203 = 203L, D204 = 204L;

    @DynamicPropertySource
    static void infrastructure(DynamicPropertyRegistry registry) {
        MySqlTestDatabase.registerFresh(registry);
        RedisTestSupport.register(registry, "permission");
    }

    @BeforeAll
    static void requireInfrastructure() {
        MySqlTestDatabase.assumeAvailable();
        RedisTestSupport.assumeAvailable();
    }

    @org.springframework.boot.test.web.server.LocalServerPort
    int port;
    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    PasswordEncoder encoder;
    @Autowired
    RbacAuthorizationLoader loader;
    @Autowired
    SysDeptMapper deptMapper;
    @Autowired
    ApplicationContext context;

    @BeforeEach
    void seed() {
        if (!SEEDED.compareAndSet(false, true)) {
            return;
        }
        // 套餐 900 只包含:用户列表、部门列表/新增/修改/删除(不含 1002 角色列表)
        jdbc.update("INSERT INTO sys_tenant_package (id, name) VALUES (900, 'pkg-small')");
        for (long menu : new long[]{1001, 1003, 1301, 1302, 1303}) {
            jdbc.update("INSERT INTO sys_package_menu (package_id, menu_id) VALUES (900, ?)", menu);
        }
        jdbc.update("INSERT INTO sys_tenant (id, code, name, package_id) VALUES (10, 't10', 'T10', 900)");
        jdbc.update("INSERT INTO sys_tenant (id, code, name, package_id) VALUES (11, 't11', 'T11', 900)");

        // 租户 10 的角色
        role(9001, T10, "r_scope2", 0, 2);          // 本部门及以下;菜单含套餐之外的 1002
        roleMenus(9001, T10, 1001, 1003, 1301, 1002);
        role(9002, T10, "r_disabled", 1, 1);        // 已停用的角色,菜单不应生效
        roleMenus(9002, T10, 1303);
        role(9003, T10, "r_custom", 0, 5);          // 自定义部门 {201,202}
        roleMenus(9003, T10, 1302);
        jdbc.update("INSERT INTO sys_role_dept (tenant_id, role_id, dept_id) VALUES (10, 9003, 201), (10, 9003, 202)");
        // 租户 11 的角色(被错误地挂到租户 10 的用户上,必须不生效)
        role(9100, T11, "r_other_tenant", 0, 1);
        roleMenus(9100, T11, 1303);

        // 租户 10 的用户
        user(9101, T10, "u1", D201);
        user(9102, T10, "u2", D201);
        user(9103, T10, "u3", D201);
        userRole(T10, 9101, 9001);
        userRole(T10, 9101, 9003);
        userRole(T10, 9101, 9100);                  // 跨租户角色
        userRole(T10, 9102, 9002);                  // 只有停用角色

        dept(D201, T10, 0, ",", "d201");
        dept(D202, T10, D201, ",201,", "d202");
        dept(D203, T10, D202, ",201,202,", "d203");
        dept(D204, T10, 0, ",", "d204");
    }

    // ---------------------------------------------------------------- 功能权限的加载

    @Test
    void permissionsAreRoleMenusIntersectedWithPackageAndIgnoreDisabledOrForeignRoles() {
        AuthorizationLoader.Snapshot u1 = loader.load(T10, 9101);
        assertThat(u1.permissions()).containsExactlyInAnyOrder(
                "system:user:list",          // 角色 9001 ∩ 套餐
                "system:dept:list",
                "system:dept:create",
                "system:dept:update");       // 角色 9003 ∩ 套餐
        assertThat(u1.permissions())
                .as("1002 在角色里但不在套餐里;1303 只在已停用角色/其他租户的角色里")
                .doesNotContain("system:role:list", "system:dept:delete");

        assertThat(loader.load(T10, 9102).permissions()).as("只有停用角色").isEmpty();
        assertThat(loader.load(T10, 9103).permissions()).as("没有任何角色").isEmpty();
    }

    @Test
    void dataScopesOfMultipleRolesAreUnioned() {
        DataScopeGrant grant = loader.load(T10, 9101).dataScope();
        assertThat(grant.types()).containsExactlyInAnyOrder(DataScopeGrant.DEPT_AND_CHILDREN, DataScopeGrant.CUSTOM);
        assertThat(grant.customDeptIds()).containsExactlyInAnyOrder(D201, D202);
        assertThat(loader.load(T10, 9102).dataScope().types()).isEmpty();
    }

    @Test
    void realLoginLoadsPermissionsAndEnforcesThemOnTheApi() {
        TestHttp http = new TestHttp(port);
        http.fetchCsrf();
        TestHttp.Response loggedIn = http.post("/api/v1/auth/login", login("t10", "u1", PASSWORD));
        assertThat(loggedIn.status()).as(loggedIn.body()).isEqualTo(200);
        List<String> permissions = new java.util.ArrayList<>();
        loggedIn.json().path("data").path("permissions").forEach(n -> permissions.add(n.asText()));
        assertThat(permissions).containsExactlyInAnyOrder(
                "system:user:list", "system:dept:list", "system:dept:create", "system:dept:update");

        // 数据范围 = 201 的子树 ∪ {201,202} = {201,202,203};204 不可见
        TestHttp.Response list = http.get("/api/v1/system/depts");
        assertThat(list.status()).isEqualTo(200);
        Set<String> names = new TreeSet<>();
        list.json().path("data").forEach(n -> names.add(n.path("name").asText()));
        assertThat(names).containsExactly("d201", "d202", "d203");

        assertThat(http.get("/api/v1/system/depts/" + D204).status()).as("范围外按 id 读取 → 不存在").isEqualTo(404);
        assertThat(http.post("/api/v1/system/depts", "{\"parentId\":" + D204 + ",\"name\":\"x\"}").status())
                .as("不能挂到范围外的部门下").isEqualTo(404);
        TestHttp.Response denied = http.post("/api/v1/auth/logout", null);   // 个人账号接口无需额外权限
        assertThat(denied.status()).isEqualTo(200);
    }

    @Test
    void roleLackingDeletePermissionIsForbiddenEvenForInScopeDepartments() {
        TestHttp http = new TestHttp(port);
        http.fetchCsrf();
        assertThat(http.post("/api/v1/auth/login", login("t10", "u1", PASSWORD)).status()).isEqualTo(200);
        TestHttp.Response r = http.delete("/api/v1/system/depts/" + D203);
        assertThat(r.status()).isEqualTo(403);
        assertThat(r.code()).isEqualTo(2001);
    }

    // ---------------------------------------------------------------- 数据权限

    @Test
    void dataScopeMatrixOnDepartmentList() throws Exception {
        assertVisible(Set.of(DataScopeGrant.ALL), Set.of(), D202, D201, D202, D203, D204);
        assertVisible(Set.of(DataScopeGrant.DEPT_AND_CHILDREN), Set.of(), D202, D202, D203);
        assertVisible(Set.of(DataScopeGrant.DEPT_AND_CHILDREN), Set.of(), D201, D201, D202, D203);
        assertVisible(Set.of(DataScopeGrant.DEPT_ONLY), Set.of(), D202, D202);
        assertVisible(Set.of(DataScopeGrant.CUSTOM), Set.of(D204), D201, D204);
        assertVisible(Set.of(DataScopeGrant.SELF_ONLY), Set.of(), D201);              // 部门表没有"创建人"维度
        assertVisible(Set.of(), Set.of(), D201);                                       // 没有任何范围
        assertVisible(Set.of(DataScopeGrant.DEPT_ONLY, DataScopeGrant.CUSTOM), Set.of(D204), D203, D203, D204);   // 并集
    }

    private void assertVisible(Set<Integer> types, Set<Long> custom, long userDept, long... expected) throws Exception {
        DataScopeGrant grant = new DataScopeGrant(types, custom);
        ResultActions result = mvc.perform(get("/api/v1/system/depts")
                .with(asUser(T10, 77L, userDept, grant, "system:dept:list")));
        result.andExpect(status().isOk());
        String json = result.andReturn().getResponse().getContentAsString();
        List<String> ids = com.jayway.jsonpath.JsonPath.read(json, "$.data[*].id");
        Set<Long> actual = new TreeSet<>();
        ids.forEach(id -> actual.add(Long.parseLong(id)));
        Set<Long> want = new TreeSet<>();
        for (long e : expected) {
            want.add(e);
        }
        assertThat(actual).as("types=%s custom=%s dept=%d", types, custom, userDept).isEqualTo(want);
    }

    @Test
    void dataAccessFailsClosedWithoutAPrincipalUnlessExplicitlyBypassed() {
        Supplier<List<SysDept>> noPrincipal = () -> deptMapper.selectVisible();
        assertThat(TenantContext.runAs(T10, noPrincipal)).as("没有登录主体 → 看不到任何数据").isEmpty();

        Supplier<List<SysDept>> bypassed = () -> DataScopeBypass.run(deptMapper::selectVisible);
        assertThat(TenantContext.runAs(T10, bypassed)).as("显式绕过 → 租户内全部").hasSize(4);

        Supplier<List<SysDept>> otherTenant = () -> DataScopeBypass.run(deptMapper::selectVisible);
        assertThat(TenantContext.runAs(T11, otherTenant)).as("绕过数据权限不绕过租户隔离").isEmpty();
    }

    // ---------------------------------------------------------------- 接口授权矩阵

    @Test
    void authorizationMatrixOnDepartmentEndpoints() throws Exception {
        record Endpoint(String name, Supplier<MockHttpServletRequestBuilder> request, String permission) {
        }
        List<Endpoint> endpoints = List.of(
                new Endpoint("list", () -> get("/api/v1/system/depts"), "system:dept:list"),
                new Endpoint("get", () -> get("/api/v1/system/depts/" + D204), "system:dept:list"),
                new Endpoint("create", () -> post("/api/v1/system/depts").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"parentId\":999999,\"name\":\"matrix-new\"}"), "system:dept:create"),
                new Endpoint("update", () -> put("/api/v1/system/depts/" + D204).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sort\":3}"), "system:dept:update"),
                // 用一个不存在的 id,避免真的删掉夹具里的部门
                new Endpoint("delete", () -> delete("/api/v1/system/depts/999999"), "system:dept:delete"));

        DataScopeGrant all = new DataScopeGrant(Set.of(DataScopeGrant.ALL), Set.of());
        Set<String> everyDeptPermission = Set.of(
                "system:dept:list", "system:dept:create", "system:dept:update", "system:dept:delete");
        for (Endpoint e : endpoints) {
            // 未登录(带有效 CSRF,排除"CSRF 先拦截"的干扰) → 401
            mvc.perform(e.request().get().with(withCsrf()))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value(2000));

            // 已登录,拥有其他全部权限但缺少这一项 → 403
            Set<String> others = new HashSet<>(everyDeptPermission);
            others.remove(e.permission());
            mvc.perform(e.request().get().with(asUserWith(all, others.toArray(String[]::new))))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value(2001));

            // 拥有该权限 → 通过鉴权(业务结果可能是 200 或 404,但不能是 401/403)
            int statusCode = mvc.perform(e.request().get().with(asUserWith(all, e.permission())))
                    .andReturn().getResponse().getStatus();
            assertThat(statusCode).as(e.name()).isNotIn(401, 403);
        }
    }

    private static RequestPostProcessor asUserWith(DataScopeGrant grant, String... permissions) {
        return asUser(T10, 88L, D201, grant, permissions);
    }

    // ---------------------------------------------------------------- 静态检查

    @Test
    void everyApiEndpointDeclaresAPermissionOrIsExplicitlyAllowlisted() {
        List<String> violations = EndpointSecurityVerifier.verify(context, Set.of(
                "/api/v1/auth/csrf",       // 登录前获取 CSRF Cookie
                "/api/v1/auth/login",      // 登录前
                "/api/v1/auth/tenants",    // 登录页的租户下拉:登录前,只返回启用租户的编码与名称
                "/api/v1/auth/logout",     // 仅需登录:个人账号接口
                "/api/v1/auth/me",
                "/api/v1/auth/profile",    // 仅需登录:查看/修改自己的资料,不涉及他人
                "/api/v1/auth/avatar",     // 仅需登录:自己的头像(读取/更换/移除)
                "/api/v1/auth/password"));
        assertThat(violations).isEmpty();
    }

    // ---------------------------------------------------------------- 夹具

    private void role(long id, long tenant, String code, int status, int dataScope) {
        jdbc.update("INSERT INTO sys_role (id, tenant_id, code, name, type, data_scope, status) VALUES (?, ?, ?, ?, 2, ?, ?)",
                id, tenant, code, code, dataScope, status);
    }

    private void roleMenus(long role, long tenant, long... menus) {
        for (long menu : menus) {
            jdbc.update("INSERT INTO sys_role_menu (tenant_id, role_id, menu_id) VALUES (?, ?, ?)", tenant, role, menu);
        }
    }

    private void user(long id, long tenant, String username, long deptId) {
        jdbc.update("""
                INSERT INTO sys_user (id, tenant_id, dept_id, username, password, nickname, status, must_change_password, failed_login_count)
                VALUES (?, ?, ?, ?, ?, ?, 0, 0, 0)
                """, id, tenant, deptId, username, encoder.encode(PASSWORD), username);
    }

    private void userRole(long tenant, long user, long role) {
        jdbc.update("INSERT INTO sys_user_role (tenant_id, user_id, role_id) VALUES (?, ?, ?)", tenant, user, role);
    }

    private void dept(long id, long tenant, long parent, String ancestors, String name) {
        jdbc.update("INSERT INTO sys_dept (id, tenant_id, parent_id, ancestors, name, sort, status) VALUES (?, ?, ?, ?, ?, 0, 0)",
                id, tenant, parent, ancestors, name);
    }
}
