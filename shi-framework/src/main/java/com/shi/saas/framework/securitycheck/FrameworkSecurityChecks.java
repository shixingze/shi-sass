package com.shi.saas.framework.securitycheck;

import com.shi.saas.framework.dataclass.DataCipher;
import com.shi.saas.framework.security.SecurityProperties;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.bind.Binder;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 内置体检项:全部读取<b>有类型的真实配置</b>(含默认值),不靠猜配置键。
 * 需要查库的业务相关检查(例如未改密账号)在各模块自己的 {@link SecurityCheckContributor} 里。
 * <p>标注"生产"的检查在非生产 profile(dev/test/local)下不作要求,直接通过并说明原因。
 */
public class FrameworkSecurityChecks implements SecurityCheckContributor {

    /** 暴露这些 Actuator 端点等于把内部信息交给任何能访问端口的人。 */
    private static final Set<String> RISKY_ENDPOINTS = Set.of(
            "env", "heapdump", "threaddump", "loggers", "beans", "mappings", "configprops", "shutdown",
            "sessions", "caches", "conditions", "scheduledtasks", "httpexchanges", "auditevents");
    private static final Set<String> ROOT_LIKE_ACCOUNTS = Set.of("root", "sa", "admin", "postgres");

    private final DataCipher cipher;
    private final ObjectProvider<Flyway> coreFlyway;

    public FrameworkSecurityChecks(DataCipher cipher, ObjectProvider<Flyway> coreFlyway) {
        this.cipher = cipher;
        this.coreFlyway = coreFlyway;
    }

    @Override
    public List<SecurityCheck> checks() {
        return List.of(
                SecurityCheck.of("https", "HTTPS", Severity.CRITICAL, this::https),
                SecurityCheck.of("session-cookie", "会话 Cookie 属性", Severity.HIGH, this::sessionCookie),
                SecurityCheck.of("password-policy", "密码策略", Severity.MEDIUM, this::passwordPolicy),
                SecurityCheck.of("login-protection", "登录防护(限流与锁定)", Severity.HIGH, this::loginProtection),
                SecurityCheck.of("session-limits", "会话并发与超时", Severity.LOW, this::sessionLimits),
                SecurityCheck.of("security-headers", "内容安全策略(CSP)", Severity.MEDIUM, this::securityHeaders),
                SecurityCheck.of("api-docs", "API 文档暴露", Severity.MEDIUM, this::apiDocs),
                SecurityCheck.of("actuator", "Actuator 端点暴露", Severity.HIGH, this::actuator),
                SecurityCheck.of("data-encryption-key", "数据加密密钥", Severity.MEDIUM, this::encryptionKey),
                SecurityCheck.of("database-account", "数据库账号", Severity.HIGH, this::databaseAccount),
                SecurityCheck.of("redis-auth", "Redis 认证", Severity.MEDIUM, this::redisAuth),
                SecurityCheck.of("flyway-state", "数据库迁移状态", Severity.HIGH, this::flywayState));
    }

    // ------------------------------------------------------------------ 传输与会话

    private CheckResult https(CheckContext c) {
        if (!c.production()) {
            return CheckResult.pass("非生产环境,不要求 HTTPS");
        }
        if (Boolean.parseBoolean(c.property("server.ssl.enabled"))) {
            return CheckResult.pass("应用自身启用了 TLS(server.ssl.enabled=true)");
        }
        String strategy = c.property("server.forward-headers-strategy");
        if (strategy != null && !strategy.isBlank() && !"none".equalsIgnoreCase(strategy)) {
            return CheckResult.pass("由反向代理终止 HTTPS,并按 " + strategy + " 解析转发头");
        }
        return CheckResult.fail("应用没有启用 TLS,也没有配置反向代理转发头解析",
                "在应用上设置 server.ssl.*,或放在 Nginx/Ingress 之后并设置 server.forward-headers-strategy=framework;"
                        + "否则会话 Cookie 与口令都会以明文传输");
    }

    private CheckResult sessionCookie(CheckContext c) {
        SecurityProperties.Session s = c.security().getSession();
        String sameSite = s.getSameSite();
        if (c.production() && !s.isCookieSecure()) {
            return CheckResult.fail("会话 Cookie 没有 Secure 属性",
                    "生产环境把 shi.security.session.cookie-secure 设为 true");
        }
        boolean validSameSite = "Lax".equalsIgnoreCase(sameSite) || "Strict".equalsIgnoreCase(sameSite);
        if (!validSameSite) {
            return CheckResult.warn("SameSite=" + sameSite + ",CSRF 防护只剩 Token 一道",
                    "把 shi.security.session.same-site 设为 Lax 或 Strict");
        }
        return CheckResult.pass("Secure=" + s.isCookieSecure() + ",SameSite=" + sameSite + ",HttpOnly 由框架固定开启");
    }

    private CheckResult sessionLimits(CheckContext c) {
        int max = c.security().getSession().getMaxPerUser();
        if (max <= 0 || max > 10) {
            return CheckResult.warn("单账号最大并发会话数为 " + max + (max <= 0 ? "(不限制)" : "(过大)"),
                    "建议把 shi.security.session.max-per-user 设为 1–10,降低账号共享与被盗用后的影响面");
        }
        // 用 Binder 解析 "30m"、"8h" 这类写法(Environment 自身没有 Duration 转换器)
        Duration timeout = Binder.get(c.environment()).bind("spring.session.timeout", Duration.class).orElse(Duration.ofMinutes(30));
        if (timeout.compareTo(Duration.ofHours(8)) > 0) {
            return CheckResult.warn("会话空闲超时 " + timeout.toHours() + " 小时,过长",
                    "把 spring.session.timeout 设为 8 小时以内(管理后台建议 30 分钟)");
        }
        return CheckResult.pass("最多 " + max + " 个并发会话,空闲超时 " + timeout.toMinutes() + " 分钟");
    }

    // ------------------------------------------------------------------ 账号

    private CheckResult passwordPolicy(CheckContext c) {
        SecurityProperties.Password p = c.security().getPassword();
        if (p.getMinLength() < 8) {
            return CheckResult.fail("密码最小长度只有 " + p.getMinLength(), "把 shi.security.password.min-length 设为 10 以上");
        }
        if (p.getMaxBytes() > 72) {
            return CheckResult.fail("允许的密码长度 " + p.getMaxBytes() + " 字节超过了 BCrypt 的 72 字节上限,超出部分会被静默忽略",
                    "把 shi.security.password.max-bytes 设为不超过 72");
        }
        if (p.getMinLength() < 10) {
            return CheckResult.warn("密码最小长度 " + p.getMinLength(), "建议 10 以上");
        }
        if (!p.isRequireLetterAndDigit()) {
            return CheckResult.warn("没有要求密码同时包含字母和数字", "保持 shi.security.password.require-letter-and-digit=true");
        }
        return CheckResult.pass("最小长度 " + p.getMinLength() + ",要求字母与数字");
    }

    private CheckResult loginProtection(CheckContext c) {
        SecurityProperties.Login l = c.security().getLogin();
        if (l.getLockThreshold() <= 0) {
            return CheckResult.fail("登录失败不会锁定账号", "把 shi.security.login.lock-threshold 设为 3–10");
        }
        if (l.getLockThreshold() > 10) {
            return CheckResult.warn("连续失败 " + l.getLockThreshold() + " 次才锁定,爆破空间过大", "建议 3–10 次");
        }
        if (l.getIpLimit() > 1000 || l.getAccountLimit() > 100) {
            return CheckResult.warn("登录限流阈值过高(IP " + l.getIpLimit() + " 次 / 账号 " + l.getAccountLimit() + " 次),等同于没有限流",
                    "恢复 shi.security.login.ip-limit / account-limit 的默认值;放宽它们只应出现在压测或集成测试里");
        }
        return CheckResult.pass("连续失败 " + l.getLockThreshold() + " 次锁定;窗口内 IP " + l.getIpLimit()
                + " 次、账号 " + l.getAccountLimit() + " 次");
    }

    // ------------------------------------------------------------------ 暴露面

    private CheckResult securityHeaders(CheckContext c) {
        String csp = c.security().getContentSecurityPolicy();
        if (csp == null || csp.isBlank()) {
            return CheckResult.fail("没有内容安全策略", "设置 shi.security.content-security-policy,至少包含 default-src 与 frame-ancestors");
        }
        String lower = csp.toLowerCase(Locale.ROOT);
        if (lower.contains("unsafe-eval")) {
            return CheckResult.fail("CSP 允许 unsafe-eval", "去掉 'unsafe-eval':它让任何 XSS 都能执行任意脚本");
        }
        if (!lower.contains("frame-ancestors")) {
            return CheckResult.warn("CSP 没有限制 frame-ancestors,页面可被嵌入(点击劫持)", "加入 frame-ancestors 'none'");
        }
        if (!lower.contains("default-src")) {
            return CheckResult.warn("CSP 没有 default-src,未列出的资源类型不受限制", "加入 default-src 'self'");
        }
        if (Arrays.stream(lower.split(";")).map(String::trim).anyMatch(d -> d.startsWith("script-src") && d.contains("unsafe-inline"))) {
            return c.production()
                    ? CheckResult.warn("script-src 允许 unsafe-inline,削弱了 XSS 防护", "生产环境去掉 script-src 的 'unsafe-inline'")
                    : CheckResult.pass("开发环境允许 script-src 'unsafe-inline'(生产应去掉)");
        }
        return CheckResult.pass("CSP 已配置,限制了 default-src 与 frame-ancestors");
    }

    private CheckResult apiDocs(CheckContext c) {
        if (c.security().isPermitApiDocs() && c.production()) {
            return CheckResult.fail("OpenAPI 文档与 Swagger UI 对未登录用户开放",
                    "生产环境保持 shi.security.permit-api-docs=false(默认值),只在 dev profile 打开");
        }
        return CheckResult.pass(c.security().isPermitApiDocs() ? "仅在非生产环境开放" : "API 文档需要登录才能访问");
    }

    private CheckResult actuator(CheckContext c) {
        String include = c.property("management.endpoints.web.exposure.include");
        List<String> exposed = include == null ? List.of()
                : Arrays.stream(include.split(",")).map(String::trim).map(s -> s.toLowerCase(Locale.ROOT)).filter(s -> !s.isEmpty()).toList();
        List<String> risky = exposed.stream().filter(e -> e.equals("*") || RISKY_ENDPOINTS.contains(e)).toList();
        if (!risky.isEmpty() && c.production()) {
            return CheckResult.fail("Actuator 暴露了敏感端点:" + String.join(", ", risky),
                    "management.endpoints.web.exposure.include 只保留 health(必要时加 info),其余端点走内网管理端口");
        }
        if ("always".equalsIgnoreCase(c.property("management.endpoint.health.show-details")) && c.production()) {
            return CheckResult.warn("健康检查对所有人展示详情(数据库、Redis 连接信息)",
                    "把 management.endpoint.health.show-details 设为 never 或 when-authorized");
        }
        return CheckResult.pass(exposed.isEmpty() ? "没有额外暴露 Actuator 端点" : "暴露的端点:" + String.join(", ", exposed));
    }

    // ------------------------------------------------------------------ 密钥与基础设施

    private CheckResult encryptionKey(CheckContext c) {
        if (!cipher.configured()) {
            return CheckResult.warn("没有配置数据加密密钥:敏感参数和加密列无法保存",
                    "设置 SHI_DATA_KEYS_V1(32 字节随机数的 Base64,生成:openssl rand -base64 32)和 SHI_DATA_ACTIVE_KEY=v1");
        }
        return CheckResult.pass("已配置数据加密密钥,当前使用 " + cipher.activeKeyId());
    }

    private CheckResult databaseAccount(CheckContext c) {
        if (!c.production()) {
            return CheckResult.pass("非生产环境,不检查数据库账号");
        }
        String runtime = c.property("spring.datasource.username");
        String migrator = c.property("shi.flyway.user");
        if (runtime != null && ROOT_LIKE_ACCOUNTS.contains(runtime.toLowerCase(Locale.ROOT))) {
            return CheckResult.fail("应用用 " + runtime + " 这类管理员账号连接数据库",
                    "为应用创建只有 DML 权限的专用账号;迁移单独用 shi.flyway.user(见文档 02 第 3.4 节)");
        }
        if (c.property("spring.datasource.password") == null || c.property("spring.datasource.password").isBlank()) {
            return CheckResult.fail("数据库口令为空", "通过 SHI_DB_PASSWORD 提供口令");
        }
        if (migrator == null || migrator.isBlank() || migrator.equals(runtime)) {
            return CheckResult.warn("迁移与运行使用同一个账号:应用被攻破时可以改表结构、删审计触发器",
                    "设置 shi.flyway.url/user/password 指向只在发布流水线里使用的迁移账号,运行账号只授予 DML 权限");
        }
        return CheckResult.pass("运行账号与迁移账号分离");
    }

    private CheckResult redisAuth(CheckContext c) {
        String password = c.property("spring.data.redis.password");
        if (c.production() && (password == null || password.isBlank())) {
            return CheckResult.warn("Redis 没有设置口令:会话(含权限集合)存放其中,任何能连上它的人都可以伪造会话",
                    "设置 SHI_REDIS_PASSWORD,并把 Redis 限制在内网");
        }
        return CheckResult.pass(c.production() ? "Redis 已设置口令" : "非生产环境,不要求 Redis 口令");
    }

    private CheckResult flywayState(CheckContext c) {
        Flyway flyway = coreFlyway.getIfAvailable();
        if (flyway == null) {
            return CheckResult.pass("未启用核心迁移(shi.flyway.enabled=false),由外部负责");
        }
        MigrationInfo[] all = flyway.info().all();
        long failed = Arrays.stream(all).filter(m -> m.getState().isFailed()).count();
        if (failed > 0) {
            return CheckResult.fail(failed + " 个迁移处于失败状态,应用无法再次启动",
                    "先排查失败原因并修复库状态(Flyway repair),再重新发布");
        }
        long pending = flyway.info().pending().length;
        if (pending > 0) {
            return CheckResult.warn(pending + " 个迁移尚未执行", "重启应用或在发布流水线中执行迁移");
        }
        return CheckResult.pass("共 " + all.length + " 个迁移,全部已执行");
    }
}
