package com.shi.saas.framework.flyway;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * 核心 + 扩展两套 Flyway 配置(文档 02 第 3.7 节)。
 * 使用 shi.flyway.* 而不是 spring.flyway.*,避免与 Spring Boot 的单实例自动配置混淆。
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "shi.flyway")
public class ShiFlywayProperties {

    private boolean enabled = true;

    /** 迁移账号(DDL 权限)。留空则使用应用数据源。生产应使用与运行账号分离的账号。 */
    private String url;
    private String user;
    private String password;

    private int connectRetries = 10;
    private String encoding = "UTF-8";

    private final Core core = new Core();
    private final Ext ext = new Ext();

    @Getter
    @Setter
    public static class Core {
        private List<String> locations = new ArrayList<>(List.of("classpath:db/migration"));
        private String table = "flyway_schema_history";
    }

    @Getter
    @Setter
    public static class Ext {
        /** 扩展项目开启后,核心迁移完成后再执行扩展迁移。 */
        private boolean enabled = false;
        private List<String> locations = new ArrayList<>(List.of("classpath:db/migration-ext"));
        private String table = "flyway_schema_history_ext";
        /** 扩展脚本不得改动 sys_ 表(静态检查,启动时执行)。 */
        private boolean lint = true;
    }
}
