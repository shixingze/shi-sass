package com.shi.saas.framework.flyway;

import lombok.extern.slf4j.Slf4j;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.util.StreamUtils;
import org.springframework.util.StringUtils;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.charset.Charset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 装配核心与扩展两个 Flyway 实例,取代 Spring Boot 默认的单实例自动配置
 * (Boot 的 FlywayConfiguration 在已存在 Flyway Bean 时整体退让)。
 */
@Slf4j
@AutoConfiguration(after = DataSourceAutoConfiguration.class, before = FlywayAutoConfiguration.class)
@ConditionalOnProperty(prefix = "shi.flyway", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(ShiFlywayProperties.class)
public class ShiFlywayAutoConfiguration {

    @Bean(name = "shiCoreFlyway")
    public Flyway shiCoreFlyway(DataSource appDataSource, ShiFlywayProperties props) {
        ShiFlywayProperties.Core core = props.getCore();
        return base(appDataSource, props, core.getLocations(), core.getTable()).load();
    }

    @Bean(name = "shiExtFlyway")
    @ConditionalOnProperty(prefix = "shi.flyway.ext", name = "enabled", havingValue = "true")
    public Flyway shiExtFlyway(DataSource appDataSource, ShiFlywayProperties props) {
        ShiFlywayProperties.Ext ext = props.getExt();
        // 核心迁移已先于扩展建好 schema,扩展自己的历史表此时还不存在:
        // 不 baseline 的话 Flyway 会报"非空 schema 但没有历史表"。
        // 基线版本设为 0,保证扩展的 V1... 及之后的脚本全部会被执行(扩展脚本版本必须大于 0)。
        return base(appDataSource, props, ext.getLocations(), ext.getTable())
                .baselineOnMigrate(true)
                .baselineVersion("0")
                .load();
    }

    @Bean(name = "shiFlywayMigrator")
    public ShiFlywayMigrator shiFlywayMigrator(@Qualifier("shiCoreFlyway") Flyway core,
                                               @Qualifier("shiExtFlyway") org.springframework.beans.factory.ObjectProvider<Flyway> ext,
                                               ShiFlywayProperties props) {
        Flyway extFlyway = ext.getIfAvailable();
        Runnable preCheck = null;
        if (extFlyway != null && props.getExt().isLint()) {
            preCheck = () -> lintExtScripts(props.getExt().getLocations());
        }
        return new ShiFlywayMigrator(core, extFlyway, preCheck, props.isRepairOnStartup());
    }

    private FluentConfiguration base(DataSource appDataSource, ShiFlywayProperties props,
                                     List<String> locations, String table) {
        DataSource target = appDataSource;
        if (StringUtils.hasText(props.getUrl())) {
            target = new DriverManagerDataSource(props.getUrl(), props.getUser(), props.getPassword());
        }
        return Flyway.configure()
                .dataSource(target)
                .locations(locations.toArray(String[]::new))
                .table(table)
                .baselineOnMigrate(false)
                .validateOnMigrate(true)
                .outOfOrder(false)
                .cleanDisabled(true)
                .encoding(props.getEncoding())
                .connectRetries(props.getConnectRetries());
    }

    private void lintExtScripts(List<String> locations) {
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        Map<String, String> scripts = new LinkedHashMap<>();
        try {
            for (String location : locations) {
                String pattern = location.endsWith("/") ? location : location + "/";
                pattern = pattern.replaceFirst("^classpath:", "classpath*:") + "**/*.sql";
                for (Resource resource : resolver.getResources(pattern)) {
                    String content = StreamUtils.copyToString(resource.getInputStream(), Charset.forName("UTF-8"));
                    scripts.put(String.valueOf(resource.getFilename()), content);
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("读取扩展迁移脚本失败", e);
        }
        List<String> violations = ExtMigrationLinter.lint(scripts);
        if (!violations.isEmpty()) {
            throw new IllegalStateException("扩展迁移违反规则(不得操作 sys_ 表):\n  " + String.join("\n  ", violations));
        }
        log.info("扩展迁移静态检查通过({} 个脚本)", scripts.size());
    }
}
