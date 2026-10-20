package com.shi.saas.server;

import com.shi.saas.framework.security.DataScopeGrant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import static com.shi.saas.test.ShiTestSecurity.asUser;
import static com.shi.saas.test.ShiTestSecurity.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 系统管理接口的授权矩阵:每个接口 未登录 → 401;拥有除所需权限外的全部其他权限 → 403;
 * 只拥有所需权限(任一) → 通过鉴权(业务结果可能是 400/404,但不能是 401/403/5xx)。
 * 新增接口忘记鉴权由 PermissionTest 的静态检查兜底;这里证明"权限点和接口的对应关系是对的"。
 */
class AdminAuthorizationMatrixTest extends AdminTestBase {

    private static final String MISSING = "987654321";

    @Autowired
    MockMvc mvc;

    private record Endpoint(String name, Supplier<MockHttpServletRequestBuilder> request, String... anyOf) {
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder builder, String content) {
        return builder.contentType(MediaType.APPLICATION_JSON).content(content);
    }

    private static List<Endpoint> endpoints() {
        String u = "/api/v1/system/users";
        String r = "/api/v1/system/roles";
        String c = "/api/v1/system/configs";
        String t = "/api/v1/system/dict-types";
        String d = "/api/v1/system/dict-data";
        List<Endpoint> list = new ArrayList<>();

        list.add(new Endpoint("user.page", () -> get(u), "system:user:list"));
        list.add(new Endpoint("user.get", () -> get(u + "/" + MISSING), "system:user:list"));
        list.add(new Endpoint("user.create", () -> json(post(u), "{\"username\":\"mx_user\",\"password\":\"Str0ng-Passw0rd\",\"nickname\":\"x\",\"deptId\":987654321}"), "system:user:create"));
        list.add(new Endpoint("user.update", () -> json(put(u + "/" + MISSING), "{}"), "system:user:update"));
        list.add(new Endpoint("user.delete", () -> delete(u + "/" + MISSING), "system:user:delete"));
        list.add(new Endpoint("user.status", () -> json(put(u + "/" + MISSING + "/status"), "{\"status\":1}"), "system:user:status"));
        list.add(new Endpoint("user.reset", () -> json(post(u + "/" + MISSING + "/reset-password"), "{}"), "system:user:reset-password"));
        list.add(new Endpoint("user.unlock", () -> json(post(u + "/" + MISSING + "/unlock"), ""), "system:user:update"));
        list.add(new Endpoint("user.roles", () -> json(put(u + "/" + MISSING + "/roles"), "{\"roleIds\":[]}"), "system:user:assign-role"));
        list.add(new Endpoint("user.kick", () -> json(post(u + "/" + MISSING + "/force-logout"), ""), "system:user:force-logout"));

        list.add(new Endpoint("role.page", () -> get(r), "system:role:list"));
        list.add(new Endpoint("role.options", () -> get(r + "/options"), "system:role:list", "system:user:list"));
        list.add(new Endpoint("role.menus.available", () -> get(r + "/assignable-menus"), "system:role:assign-menu"));
        list.add(new Endpoint("role.get", () -> get(r + "/" + MISSING), "system:role:list"));
        list.add(new Endpoint("role.create", () -> json(post(r), "{\"code\":\"mx_role\",\"name\":\"x\"}"), "system:role:create"));
        list.add(new Endpoint("role.update", () -> json(put(r + "/" + MISSING), "{}"), "system:role:update"));
        list.add(new Endpoint("role.delete", () -> delete(r + "/" + MISSING), "system:role:delete"));
        list.add(new Endpoint("role.menus", () -> json(put(r + "/" + MISSING + "/menus"), "{\"menuIds\":[]}"), "system:role:assign-menu"));
        list.add(new Endpoint("role.scope", () -> json(put(r + "/" + MISSING + "/data-scope"), "{\"dataScope\":4}"), "system:role:assign-menu"));

        list.add(new Endpoint("config.page", () -> get(c), "system:config:list"));
        list.add(new Endpoint("config.get", () -> get(c + "/" + MISSING), "system:config:list"));
        list.add(new Endpoint("config.create", () -> json(post(c), "{\"configKey\":\"mx.key\",\"configValue\":\"v\",\"name\":\"x\"}"), "system:config:create"));
        list.add(new Endpoint("config.update", () -> json(put(c + "/" + MISSING), "{}"), "system:config:update"));
        list.add(new Endpoint("config.delete", () -> delete(c + "/" + MISSING), "system:config:delete"));

        list.add(new Endpoint("dict.type.page", () -> get(t), "system:dict:list"));
        list.add(new Endpoint("dict.type.create", () -> json(post(t), "{\"type\":\"mx_type\",\"name\":\"x\"}"), "system:dict:create"));
        list.add(new Endpoint("dict.type.update", () -> json(put(t + "/" + MISSING), "{}"), "system:dict:update"));
        list.add(new Endpoint("dict.type.delete", () -> delete(t + "/" + MISSING), "system:dict:delete"));
        list.add(new Endpoint("dict.data.list", () -> get(d + "?dictType=x"), "system:dict:list"));
        list.add(new Endpoint("dict.data.options", () -> get(d + "/options?dictType=x"), "system:dict:list"));
        list.add(new Endpoint("dict.data.create", () -> json(post(d), "{\"dictType\":\"mx_none\",\"label\":\"x\",\"value\":\"1\"}"), "system:dict:create"));
        list.add(new Endpoint("dict.data.update", () -> json(put(d + "/" + MISSING), "{}"), "system:dict:update"));
        list.add(new Endpoint("dict.data.delete", () -> delete(d + "/" + MISSING), "system:dict:delete"));

        String tn = "/api/v1/system/tenants";
        list.add(new Endpoint("tenant.page", () -> get(tn), "system:tenant:list"));
        list.add(new Endpoint("tenant.get", () -> get(tn + "/" + MISSING), "system:tenant:list"));
        list.add(new Endpoint("tenant.create", () -> json(post(tn), "{\"code\":\"mx_tenant\",\"name\":\"x\",\"packageId\":987654321,\"adminUsername\":\"mx_admin\"}"), "system:tenant:create"));
        list.add(new Endpoint("tenant.update", () -> json(put(tn + "/" + MISSING), "{\"name\":\"x\",\"packageId\":987654321,\"maxUsers\":-1,\"status\":0}"), "system:tenant:update"));
        list.add(new Endpoint("tenant.status", () -> json(put(tn + "/" + MISSING + "/status"), "{\"status\":1}"), "system:tenant:update"));
        list.add(new Endpoint("tenant.delete", () -> delete(tn + "/" + MISSING), "system:tenant:delete"));
        list.add(new Endpoint("tenant.admins", () -> get(tn + "/" + MISSING + "/admins"), "system:tenant:reset-admin-password"));
        list.add(new Endpoint("tenant.reset-admin-password", () -> json(post(tn + "/" + MISSING + "/reset-admin-password"), "{\"reason\":\"matrix check\"}"),
                "system:tenant:reset-admin-password"));

        String pk = "/api/v1/system/tenant-packages";
        list.add(new Endpoint("package.page", () -> get(pk), "system:tenant-package:list"));
        list.add(new Endpoint("package.options", () -> get(pk + "/options"), "system:tenant:list", "system:tenant-package:list"));
        list.add(new Endpoint("package.menu-options", () -> get(pk + "/menu-options"), "system:tenant-package:create", "system:tenant-package:update"));
        list.add(new Endpoint("package.get", () -> get(pk + "/" + MISSING), "system:tenant-package:list"));
        list.add(new Endpoint("package.create", () -> json(post(pk), "{\"name\":\"mx_pkg\",\"menuIds\":[987654321]}"), "system:tenant-package:create"));
        list.add(new Endpoint("package.update", () -> json(put(pk + "/" + MISSING), "{}"), "system:tenant-package:update"));
        list.add(new Endpoint("package.delete", () -> delete(pk + "/" + MISSING), "system:tenant-package:delete"));

        String mn = "/api/v1/system/menus";
        list.add(new Endpoint("menu.list", () -> get(mn), "system:menu:list"));
        list.add(new Endpoint("menu.get", () -> get(mn + "/" + MISSING), "system:menu:list"));
        list.add(new Endpoint("menu.create", () -> json(post(mn), "{\"parentId\":987654321,\"name\":\"x\",\"type\":2,\"permission\":\"mx:menu:list\",\"path\":\"/mx\"}"), "system:menu:create"));
        list.add(new Endpoint("menu.update", () -> json(put(mn + "/" + MISSING), "{}"), "system:menu:update"));
        list.add(new Endpoint("menu.delete", () -> delete(mn + "/" + MISSING), "system:menu:delete"));
        return list;
    }

    @Test
    void everyAdminEndpointEnforcesExactlyItsDeclaredPermission() throws Exception {
        DataScopeGrant all = new DataScopeGrant(Set.of(DataScopeGrant.ALL), Set.of());
        Set<String> universe = new HashSet<>(jdbc.queryForList(
                "SELECT permission FROM sys_menu WHERE permission IS NOT NULL AND permission <> ''", String.class));

        List<Endpoint> endpoints = endpoints();
        assertThat(endpoints).hasSizeGreaterThanOrEqualTo(30);
        for (Endpoint e : endpoints) {
            mvc.perform(e.request().get().with(withCsrf()))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value(2000));

            Set<String> others = new HashSet<>(universe);
            for (String needed : e.anyOf()) {
                others.remove(needed);
            }
            mvc.perform(e.request().get().with(asUser(1L, 88L, DEPT_ROOT, all, others.toArray(String[]::new))))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value(2001));

            for (String needed : e.anyOf()) {
                int code = mvc.perform(e.request().get().with(asUser(1L, 88L, DEPT_ROOT, all, needed)))
                        .andReturn().getResponse().getStatus();
                assertThat(code).as("%s 持有 %s", e.name(), needed).isNotIn(401, 403).isLessThan(500);
            }
        }
    }

    @Test
    void theSeededPermissionCatalogCoversEveryDeclaredPermission() {
        Set<String> seeded = new HashSet<>(jdbc.queryForList("SELECT permission FROM sys_menu WHERE permission IS NOT NULL", String.class));
        for (Endpoint e : endpoints()) {
            assertThat(seeded).as("%s 声明的权限点必须存在于菜单表,否则没有任何人能被授予", e.name()).contains(e.anyOf());
        }
    }
}
