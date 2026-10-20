package com.shi.saas.framework.securitycheck;

import com.shi.saas.framework.dataclass.DataCipher;
import com.shi.saas.framework.dataclass.DataClassProperties;
import com.shi.saas.framework.security.SecurityProperties;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationInfoService;
import org.flywaydb.core.api.MigrationState;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.env.MockEnvironment;

import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class FrameworkSecurityChecksTest {

    private static final DataCipher NO_KEY = DataCipher.from(new DataClassProperties());

    private static DataCipher withKey() {
        DataClassProperties p = new DataClassProperties();
        p.setKeys(new LinkedHashMap<>(Map.of("k1", Base64.getEncoder().encodeToString(new byte[32]))));
        return DataCipher.from(p);
    }

    @SuppressWarnings("unchecked")
    private static ObjectProvider<Flyway> flyway(Flyway value) {
        ObjectProvider<Flyway> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(value);
        return provider;
    }

    /** 默认是"生产 + 框架默认配置"。 */
    private static CheckResult run(String id, DataCipher cipher, Flyway flyway, MockEnvironment env, SecurityProperties props) {
        SecurityCheck check = new FrameworkSecurityChecks(cipher, flyway(flyway)).checks().stream()
                .filter(c -> c.id().equals(id)).findFirst().orElseThrow(() -> new AssertionError("没有体检项 " + id));
        return check.run(new CheckContext(env, props));
    }

    private static CheckResult run(String id, MockEnvironment env, SecurityProperties props) {
        return run(id, NO_KEY, null, env, props);
    }

    private static CheckResult prod(String id, Consumer<SecurityProperties> tweak, String... envPairs) {
        SecurityProperties props = new SecurityProperties();
        tweak.accept(props);
        MockEnvironment env = new MockEnvironment();
        for (int i = 0; i < envPairs.length; i += 2) {
            env.setProperty(envPairs[i], envPairs[i + 1]);
        }
        return run(id, env, props);
    }

    private static CheckResult dev(String id, Consumer<SecurityProperties> tweak, String... envPairs) {
        SecurityProperties props = new SecurityProperties();
        tweak.accept(props);
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("dev");
        for (int i = 0; i < envPairs.length; i += 2) {
            env.setProperty(envPairs[i], envPairs[i + 1]);
        }
        return run(id, env, props);
    }

    private static final Consumer<SecurityProperties> DEFAULTS = p -> {
    };

    // ------------------------------------------------------------------ 上下文

    @Test
    void noActiveProfileMeansProductionAndDevTestLocalAreNot() {
        SecurityProperties props = new SecurityProperties();
        assertThat(new CheckContext(new MockEnvironment(), props).production()).isTrue();
        for (String profile : List.of("dev", "test", "local", "DEV")) {
            MockEnvironment env = new MockEnvironment();
            env.setActiveProfiles(profile);
            assertThat(new CheckContext(env, props).production()).as(profile).isFalse();
        }
        MockEnvironment prodLike = new MockEnvironment();
        prodLike.setActiveProfiles("prod", "dev-tools");
        assertThat(new CheckContext(prodLike, props).production()).isTrue();
    }

    // ------------------------------------------------------------------ HTTPS 与 Cookie

    @Test
    void httpsIsRequiredInProductionEitherByTlsOrByAProxyThatForwardsHeaders() {
        assertThat(prod("https", DEFAULTS).status()).isEqualTo(Status.FAIL);
        assertThat(prod("https", DEFAULTS, "server.ssl.enabled", "true").status()).isEqualTo(Status.PASS);
        assertThat(prod("https", DEFAULTS, "server.forward-headers-strategy", "framework").status()).isEqualTo(Status.PASS);
        assertThat(prod("https", DEFAULTS, "server.forward-headers-strategy", "none").status()).isEqualTo(Status.FAIL);
        assertThat(dev("https", DEFAULTS).status()).isEqualTo(Status.PASS);
    }

    @Test
    void sessionCookieMustBeSecureInProductionAndSameSiteMustBeLaxOrStrict() {
        assertThat(prod("session-cookie", DEFAULTS).status()).as("框架默认值就是安全的").isEqualTo(Status.PASS);
        assertThat(prod("session-cookie", p -> p.getSession().setCookieSecure(false)).status()).isEqualTo(Status.FAIL);
        assertThat(dev("session-cookie", p -> p.getSession().setCookieSecure(false)).status()).isEqualTo(Status.PASS);
        assertThat(prod("session-cookie", p -> p.getSession().setSameSite("None")).status()).isEqualTo(Status.WARN);
        assertThat(prod("session-cookie", p -> p.getSession().setSameSite("Strict")).status()).isEqualTo(Status.PASS);
    }

    // ------------------------------------------------------------------ 账号

    @Test
    void passwordPolicyIsJudgedFromTheTypedProperties() {
        assertThat(prod("password-policy", DEFAULTS).status()).isEqualTo(Status.PASS);
        assertThat(prod("password-policy", p -> p.getPassword().setMinLength(6)).status()).isEqualTo(Status.FAIL);
        assertThat(prod("password-policy", p -> p.getPassword().setMinLength(9)).status()).isEqualTo(Status.WARN);
        assertThat(prod("password-policy", p -> p.getPassword().setRequireLetterAndDigit(false)).status()).isEqualTo(Status.WARN);
        CheckResult bcrypt = prod("password-policy", p -> p.getPassword().setMaxBytes(128));
        assertThat(bcrypt.status()).isEqualTo(Status.FAIL);
        assertThat(bcrypt.message()).contains("72");
    }

    @Test
    void loginProtectionFlagsDisabledLockoutAndEffectivelyUnlimitedRateLimits() {
        assertThat(prod("login-protection", DEFAULTS).status()).isEqualTo(Status.PASS);
        assertThat(prod("login-protection", p -> p.getLogin().setLockThreshold(0)).status()).isEqualTo(Status.FAIL);
        assertThat(prod("login-protection", p -> p.getLogin().setLockThreshold(50)).status()).isEqualTo(Status.WARN);
        CheckResult unlimited = prod("login-protection", p -> p.getLogin().setIpLimit(100000));
        assertThat(unlimited.status()).isEqualTo(Status.WARN);
        assertThat(unlimited.advice()).contains("默认值");
        assertThat(prod("login-protection", p -> p.getLogin().setAccountLimit(100000)).status()).isEqualTo(Status.WARN);
    }

    @Test
    void sessionLimitsCheckConcurrencyAndIdleTimeout() {
        assertThat(prod("session-limits", DEFAULTS).status()).isEqualTo(Status.PASS);
        assertThat(prod("session-limits", p -> p.getSession().setMaxPerUser(0)).status()).isEqualTo(Status.WARN);
        assertThat(prod("session-limits", p -> p.getSession().setMaxPerUser(30)).status()).isEqualTo(Status.WARN);
        assertThat(prod("session-limits", DEFAULTS, "spring.session.timeout", "24h").status()).isEqualTo(Status.WARN);
        assertThat(prod("session-limits", DEFAULTS, "spring.session.timeout", "30m").status()).isEqualTo(Status.PASS);
    }

    // ------------------------------------------------------------------ 暴露面

    @Test
    void cspMustLimitFramingAndMustNotAllowEval() {
        assertThat(prod("security-headers", DEFAULTS).status()).as("默认策略合格").isEqualTo(Status.PASS);
        assertThat(prod("security-headers", p -> p.setContentSecurityPolicy("")).status()).isEqualTo(Status.FAIL);
        assertThat(prod("security-headers", p -> p.setContentSecurityPolicy("default-src 'self'; script-src 'unsafe-eval'; frame-ancestors 'none'")).status())
                .isEqualTo(Status.FAIL);
        assertThat(prod("security-headers", p -> p.setContentSecurityPolicy("default-src 'self'")).status()).isEqualTo(Status.WARN);
        assertThat(prod("security-headers", p -> p.setContentSecurityPolicy("frame-ancestors 'none'")).status()).isEqualTo(Status.WARN);
        String inline = "default-src 'self'; script-src 'self' 'unsafe-inline'; frame-ancestors 'none'";
        assertThat(prod("security-headers", p -> p.setContentSecurityPolicy(inline)).status()).isEqualTo(Status.WARN);
        assertThat(dev("security-headers", p -> p.setContentSecurityPolicy(inline)).status()).isEqualTo(Status.PASS);
    }

    @Test
    void apiDocsMustNotBePublicInProduction() {
        assertThat(prod("api-docs", DEFAULTS).status()).isEqualTo(Status.PASS);
        assertThat(prod("api-docs", p -> p.setPermitApiDocs(true)).status()).isEqualTo(Status.FAIL);
        assertThat(dev("api-docs", p -> p.setPermitApiDocs(true)).status()).isEqualTo(Status.PASS);
    }

    @Test
    void actuatorSensitiveEndpointsFailInProductionOnly() {
        assertThat(prod("actuator", DEFAULTS).status()).isEqualTo(Status.PASS);
        assertThat(prod("actuator", DEFAULTS, "management.endpoints.web.exposure.include", "health,info").status()).isEqualTo(Status.PASS);
        CheckResult star = prod("actuator", DEFAULTS, "management.endpoints.web.exposure.include", "*");
        assertThat(star.status()).isEqualTo(Status.FAIL);
        CheckResult env = prod("actuator", DEFAULTS, "management.endpoints.web.exposure.include", "health, Env ,heapdump");
        assertThat(env.status()).isEqualTo(Status.FAIL);
        assertThat(env.message()).contains("env").contains("heapdump");
        assertThat(dev("actuator", DEFAULTS, "management.endpoints.web.exposure.include", "*").status()).isEqualTo(Status.PASS);
        assertThat(prod("actuator", DEFAULTS, "management.endpoint.health.show-details", "always").status()).isEqualTo(Status.WARN);
    }

    // ------------------------------------------------------------------ 密钥与基础设施

    @Test
    void encryptionKeyCheckReportsConfigurationButNeverTheKey() {
        SecurityProperties props = new SecurityProperties();
        CheckResult missing = run("data-encryption-key", NO_KEY, null, new MockEnvironment(), props);
        assertThat(missing.status()).isEqualTo(Status.WARN);
        assertThat(missing.advice()).contains("openssl rand -base64 32");

        CheckResult ok = run("data-encryption-key", withKey(), null, new MockEnvironment(), props);
        assertThat(ok.status()).isEqualTo(Status.PASS);
        assertThat(ok.message()).contains("k1").doesNotContain(Base64.getEncoder().encodeToString(new byte[32]));
    }

    @Test
    void databaseAccountMustNotBeRootAndMigrationShouldUseADifferentAccount() {
        String url = "spring.datasource.url";
        assertThat(prod("database-account", DEFAULTS, "spring.datasource.username", "root", "spring.datasource.password", "x").status())
                .isEqualTo(Status.FAIL);
        assertThat(prod("database-account", DEFAULTS, "spring.datasource.username", "shi_app").status()).as("口令为空").isEqualTo(Status.FAIL);
        assertThat(prod("database-account", DEFAULTS, "spring.datasource.username", "shi_app", "spring.datasource.password", "x").status())
                .as("没有单独的迁移账号").isEqualTo(Status.WARN);
        assertThat(prod("database-account", DEFAULTS, "spring.datasource.username", "shi_app", "spring.datasource.password", "x",
                "shi.flyway.user", "shi_app").status()).isEqualTo(Status.WARN);
        assertThat(prod("database-account", DEFAULTS, "spring.datasource.username", "shi_app", "spring.datasource.password", "x",
                "shi.flyway.user", "shi_migrator").status()).isEqualTo(Status.PASS);
        assertThat(dev("database-account", DEFAULTS, "spring.datasource.username", "root").status()).isEqualTo(Status.PASS);
        assertThat(url).isNotNull();
    }

    @Test
    void databaseAccountMessagesNeverContainThePassword() {
        CheckResult r = prod("database-account", DEFAULTS, "spring.datasource.username", "shi_app",
                "spring.datasource.password", "Sup3r-Secret-DB-Pw");
        assertThat(r.message() + r.advice()).doesNotContain("Sup3r-Secret-DB-Pw");
    }

    @Test
    void redisNeedsAPasswordInProduction() {
        assertThat(prod("redis-auth", DEFAULTS).status()).isEqualTo(Status.WARN);
        assertThat(prod("redis-auth", DEFAULTS, "spring.data.redis.password", "x").status()).isEqualTo(Status.PASS);
        assertThat(dev("redis-auth", DEFAULTS).status()).isEqualTo(Status.PASS);
    }

    @Test
    void flywayStateFailsOnFailedMigrationsAndWarnsOnPendingOnes() {
        SecurityProperties props = new SecurityProperties();
        assertThat(run("flyway-state", NO_KEY, null, new MockEnvironment(), props).status()).as("未启用核心迁移").isEqualTo(Status.PASS);

        assertThat(flywayWith(MigrationState.SUCCESS, 0).status()).isEqualTo(Status.PASS);
        assertThat(flywayWith(MigrationState.FAILED, 0).status()).isEqualTo(Status.FAIL);
        assertThat(flywayWith(MigrationState.SUCCESS, 2).status()).isEqualTo(Status.WARN);
    }

    private CheckResult flywayWith(MigrationState state, int pending) {
        Flyway flyway = mock(Flyway.class);
        MigrationInfoService info = mock(MigrationInfoService.class);
        MigrationInfo applied = mock(MigrationInfo.class);
        when(applied.getState()).thenReturn(state);
        when(info.all()).thenReturn(new MigrationInfo[]{applied});
        when(info.pending()).thenReturn(new MigrationInfo[pending]);
        when(flyway.info()).thenReturn(info);
        return run("flyway-state", NO_KEY, flyway, new MockEnvironment(), new SecurityProperties());
    }

    @Test
    void everyBuiltInCheckHasAUniqueIdTitleAndSeverity() {
        List<SecurityCheck> checks = new FrameworkSecurityChecks(NO_KEY, flyway(null)).checks();
        assertThat(checks).extracting(SecurityCheck::id).doesNotHaveDuplicates().allMatch(id -> id.matches("[a-z][a-z0-9-]+"));
        assertThat(checks).allSatisfy(c -> {
            assertThat(c.title()).isNotBlank();
            assertThat(c.severity()).isNotNull();
        });
    }
}
