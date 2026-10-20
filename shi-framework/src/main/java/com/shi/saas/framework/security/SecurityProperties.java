package com.shi.saas.framework.security;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/** 认证与会话相关配置(shi.security.*)。 */
@Getter
@Setter
@ConfigurationProperties(prefix = "shi.security")
public class SecurityProperties {

    private final Session session = new Session();
    private final Login login = new Login();
    private final Password password = new Password();

    /** 是否放行 OpenAPI 文档与 Swagger UI。生产保持 false,开发 profile 打开。 */
    private boolean permitApiDocs = false;

    /** 内容安全策略。开发时若要使用 Swagger UI,可在 dev profile 放宽。 */
    private String contentSecurityPolicy =
            "default-src 'self'; img-src 'self' data:; style-src 'self' 'unsafe-inline'; "
                    + "frame-ancestors 'none'; base-uri 'self'; form-action 'self'";

    /** Redis 键前缀。测试用随机前缀隔离,多环境共用同一 Redis 时按环境区分。 */
    private String redisKeyPrefix = "shi:";

    @Getter
    @Setter
    public static class Session {
        private String cookieName = "SHI_SESSION";
        /** 生产必须为 true;本地用 http 开发时在 dev profile 置 false。 */
        private boolean cookieSecure = true;
        private String sameSite = "Lax";
        /** 单账号最大并发会话数,超出时淘汰最旧的会话。 */
        private int maxPerUser = 5;
    }

    @Getter
    @Setter
    public static class Login {
        /** 同一 IP 在窗口内允许的登录尝试次数。 */
        private int ipLimit = 30;
        private Duration ipWindow = Duration.ofMinutes(5);
        /** 同一(租户+账号)在窗口内允许的登录尝试次数。 */
        private int accountLimit = 10;
        private Duration accountWindow = Duration.ofMinutes(15);
        /** 连续失败多少次后锁定账号。 */
        private int lockThreshold = 5;
        private Duration lockDuration = Duration.ofMinutes(15);
    }

    @Getter
    @Setter
    public static class Password {
        private int minLength = 10;
        /** 以 UTF-8 字节计。BCrypt 只处理前 72 字节,超过的部分会被静默忽略,因此直接拒绝。 */
        private int maxBytes = 72;
        private boolean requireLetterAndDigit = true;
    }
}
