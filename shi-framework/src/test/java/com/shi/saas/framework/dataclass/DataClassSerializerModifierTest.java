package com.shi.saas.framework.dataclass;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.shi.saas.framework.security.DataScopeGrant;
import com.shi.saas.framework.security.ShiPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DataClassSerializerModifierTest {

    record UserView(
            Long id,
            @DataClass(Level.PUBLIC) String username,
            @DataClass(value = Level.CONFIDENTIAL, mask = MaskType.EMAIL) String email,
            @DataClass(value = Level.RESTRICTED, mask = MaskType.MOBILE) String mobile,
            @DataClass(Level.RESTRICTED) String note,
            @DataClass(value = Level.RESTRICTED, mask = MaskType.NONE) String oneTimePassword,
            String plain) {
    }

    static class Pojo {
        @DataClass(Level.RESTRICTED)
        public String secret = "pojo-secret";
    }

    record Broken(@DataClass(Level.RESTRICTED) Integer pin) {
    }

    private final ObjectMapper mapper = mapper();

    private static ObjectMapper mapper() {
        SimpleModule module = new SimpleModule();
        module.setSerializerModifier(new DataClassSerializerModifier());
        ObjectMapper m = new ObjectMapper().registerModule(module);
        // 与应用一致:Long 输出为字符串;null 不输出
        m.registerModule(new SimpleModule().addSerializer(Long.class, ToStringSerializer.instance));
        m.setDefaultPropertyInclusion(JsonInclude.Include.NON_NULL);
        return m;
    }

    @AfterEach
    void clean() {
        RequestContextHolder.resetRequestAttributes();
        SecurityContextHolder.clearContext();
    }

    private static void request() {
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
    }

    private static void loginWith(String... permissions) {
        ShiPrincipal principal = ShiPrincipal.ofUser(1, 10, "boss", "Boss", 100L, false, Set.of(permissions),
                new DataScopeGrant(Set.of(DataScopeGrant.ALL), Set.of()));
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(principal, null, AuthorityUtils.NO_AUTHORITIES));
    }

    private static UserView user() {
        return new UserView(1234567890123456789L, "alice", "alice@example.com", "13812345678", "secret note",
                "Gen-Pass-123", "visible");
    }

    @Test
    void sensitivePropertiesAreMaskedByDefaultAndTheRestOfTheShapeIsUntouched() throws Exception {
        request();
        loginWith();   // 没有任何权限

        var json = mapper.readTree(mapper.writeValueAsString(user()));

        assertThat(json.get("id").asText()).as("Long 仍是字符串").isEqualTo("1234567890123456789");
        assertThat(json.get("id").isTextual()).isTrue();
        assertThat(json.get("username").asText()).isEqualTo("alice");
        assertThat(json.get("email").asText()).isEqualTo("a***@example.com");
        assertThat(json.get("mobile").asText()).isEqualTo("138****5678");
        assertThat(json.get("note").asText()).isEqualTo("******");
        assertThat(json.get("oneTimePassword").asText()).as("显式 NONE 不脱敏").isEqualTo("Gen-Pass-123");
        assertThat(json.get("plain").asText()).isEqualTo("visible");
    }

    @Test
    void nullsStayNullAndFollowTheMappersInclusionRule() throws Exception {
        request();
        UserView withNulls = new UserView(1L, "alice", null, null, null, null, null);

        var json = mapper.readTree(mapper.writeValueAsString(withNulls));

        assertThat(json.has("email")).as("NON_NULL 仍然生效").isFalse();
        assertThat(json.has("mobile")).isFalse();
    }

    @Test
    void holdingThePermissionAloneDoesNotUnmaskAnything() throws Exception {
        request();
        loginWith(UnmaskContext.PERMISSION);

        var json = mapper.readTree(mapper.writeValueAsString(user()));

        assertThat(json.get("mobile").asText()).isEqualTo("138****5678");
        assertThat(json.get("email").asText()).isEqualTo("a***@example.com");
    }

    @Test
    void anExplicitAllowWithThePermissionReturnsPlaintext() throws Exception {
        request();
        loginWith(UnmaskContext.PERMISSION);
        UnmaskContext.allow();

        var json = mapper.readTree(mapper.writeValueAsString(user()));

        assertThat(json.get("mobile").asText()).isEqualTo("13812345678");
        assertThat(json.get("email").asText()).isEqualTo("alice@example.com");
        assertThat(json.get("note").asText()).isEqualTo("secret note");
    }

    @Test
    void allowWithoutThePermissionIsRefused() {
        request();
        loginWith("system:user:list");
        assertThatThrownBy(UnmaskContext::allow).isInstanceOf(AccessDeniedException.class);

        SecurityContextHolder.clearContext();
        assertThatThrownBy(UnmaskContext::allow).as("未登录").isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void thePermissionIsCheckedAgainAtSerializationTime() throws Exception {
        request();
        loginWith(UnmaskContext.PERMISSION);
        UnmaskContext.allow();
        loginWith();   // 序列化之前权限被收回

        var json = mapper.readTree(mapper.writeValueAsString(user()));

        assertThat(json.get("mobile").asText()).isEqualTo("138****5678");
    }

    @Test
    void outsideARequestEverythingStaysMasked() throws Exception {
        var json = mapper.readTree(mapper.writeValueAsString(user()));
        assertThat(json.get("mobile").asText()).isEqualTo("138****5678");
        assertThat(json.get("note").asText()).isEqualTo("******");
    }

    @Test
    void worksForPlainFieldsAndNotJustRecords() throws Exception {
        request();
        assertThat(mapper.readTree(mapper.writeValueAsString(new Pojo())).get("secret").asText()).isEqualTo("******");
    }

    @Test
    void anHighLevelOnANonStringPropertyFailsLoudlyInsteadOfBeingIgnored() {
        assertThatThrownBy(() -> mapper.writeValueAsString(new Broken(1234)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Broken.pin")
                .hasMessageContaining("只有 String 属性可以脱敏");
    }
}
