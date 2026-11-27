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

    /**
     * 启动迁移前先执行 repair:用本地脚本的校验和覆盖历史表里已执行脚本的校验和。
     * 仅用于"已执行过的迁移脚本被有意修改"的场景(本地/开发库);生产保持 false,
     * 生产上的脚本变更新增 V 版本脚本,而不是改旧的。
     */
    private boolean repairOnStartup = false;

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
