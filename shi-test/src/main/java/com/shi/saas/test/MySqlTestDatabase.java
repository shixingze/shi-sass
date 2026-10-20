package com.shi.saas.test;

import org.junit.jupiter.api.Assumptions;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.MySQLContainer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

/**
 * 集成测试用的真实 MySQL。优先级:
 * <ol>
 *   <li>外部 MySQL(环境变量/系统属性 {@code SHI_IT_MYSQL_ADMIN_URL / _USER / _PASSWORD}):
 *       为本 JVM 创建一个随机名称的临时库,JVM 退出时删除;</li>
 *   <li>Docker 可用时使用 Testcontainers 启动 MySQL 8.4;</li>
 *   <li>都没有则 {@link #assumeAvailable()} 让测试被跳过(不是失败)。</li>
 * </ol>
 * 管理账号需要有 CREATE/DROP DATABASE 权限;临时库与账号权限对应,不会触碰其他库。
 */
public final class MySqlTestDatabase {

    private static final String PARAMS =
            "?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&useSSL=false&allowPublicKeyRetrieval=true";

    private static volatile Handle shared;

    private MySqlTestDatabase() {
    }

    public record Handle(String url, String user, String password, String databaseName) {
    }

    /** 没有可用数据库时跳过当前测试。 */
    public static void assumeAvailable() {
        Assumptions.assumeTrue(open() != null,
                "未找到可用 MySQL:请设置 SHI_IT_MYSQL_ADMIN_URL/_USER/_PASSWORD,或启动 Docker");
    }

    /** 把连接信息注入 Spring 的 spring.datasource.*(用于 @DynamicPropertySource)。 */
    public static void register(DynamicPropertyRegistry registry) {
        Handle handle = open();
        if (handle == null) {
            return;
        }
        registry.add("spring.datasource.url", handle::url);
        registry.add("spring.datasource.username", handle::user);
        registry.add("spring.datasource.password", handle::password);
    }

    /**
     * 为"会修改全局状态"的测试类(例如会改初始管理员密码)注入一个全新的独立数据库,
     * 避免与同一 JVM 里其他测试类共享的库互相影响。使用 Docker 回退时仍共用同一个容器库。
     */
    public static void registerFresh(DynamicPropertyRegistry registry) {
        Handle handle = createExternalDatabase();
        if (handle == null) {
            register(registry);
            return;
        }
        registry.add("spring.datasource.url", handle::url);
        registry.add("spring.datasource.username", handle::user);
        registry.add("spring.datasource.password", handle::password);
    }

    public static synchronized Handle open() {
        if (shared != null) {
            return shared;
        }
        Handle external = openExternal();
        if (external != null) {
            shared = external;
            return shared;
        }
        Handle container = openContainer();
        shared = container;
        return shared;
    }

    private static Handle openExternal() {
        return createExternalDatabase();
    }

    /** 每次调用都在外部 MySQL 上创建一个新的随机名称临时库(JVM 退出时删除)。 */
    private static Handle createExternalDatabase() {
        String adminUrl = setting("SHI_IT_MYSQL_ADMIN_URL");
        String user = setting("SHI_IT_MYSQL_ADMIN_USER");
        String password = setting("SHI_IT_MYSQL_ADMIN_PASSWORD");
        if (adminUrl == null || user == null) {
            return null;
        }
        String dbName = "shi_it_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        String base = adminUrl.endsWith("/") ? adminUrl : adminUrl + "/";
        try (Connection c = DriverManager.getConnection(base + PARAMS, user, password == null ? "" : password);
             Statement s = c.createStatement()) {
            s.execute("CREATE DATABASE `" + dbName + "` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
        } catch (SQLException e) {
            throw new IllegalStateException("无法在外部 MySQL 上创建测试库,请检查 SHI_IT_MYSQL_ADMIN_*: " + e.getMessage(), e);
        }
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try (Connection c = DriverManager.getConnection(base + PARAMS, user, password == null ? "" : password);
                 Statement s = c.createStatement()) {
                s.execute("DROP DATABASE IF EXISTS `" + dbName + "`");
            } catch (SQLException ignored) {
                // 退出阶段尽力清理
            }
        }, "shi-it-drop-db"));
        return new Handle(base + dbName + PARAMS, user, password == null ? "" : password, dbName);
    }

    private static Handle openContainer() {
        boolean docker;
        try {
            docker = DockerClientFactory.instance().isDockerAvailable();
        } catch (Throwable t) {
            docker = false;
        }
        if (!docker) {
            return null;
        }
        MySQLContainer<?> container = new MySQLContainer<>("mysql:8.4")
                .withDatabaseName("shi_it")
                .withUsername("shi_it")
                .withPassword("shi_it_pw")
                .withCommand("--character-set-server=utf8mb4", "--collation-server=utf8mb4_0900_ai_ci");
        container.start();
        Runtime.getRuntime().addShutdownHook(new Thread(container::stop, "shi-it-stop-mysql"));
        return new Handle(container.getJdbcUrl() + PARAMS.replace("?", "&"),
                container.getUsername(), container.getPassword(), container.getDatabaseName());
    }

    private static String setting(String key) {
        String value = System.getProperty(key);
        if (value == null || value.isBlank()) {
            value = System.getenv(key);
        }
        return value == null || value.isBlank() ? null : value;
    }
}
