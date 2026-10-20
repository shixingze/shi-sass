package com.shi.saas.framework.flyway;

import lombok.extern.slf4j.Slf4j;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.springframework.beans.factory.InitializingBean;

/** 先执行核心迁移,再执行扩展迁移(若启用)。需要 schema 的 Bean 用 {@code @DependsOn("shiFlywayMigrator")}。 */
@Slf4j
public class ShiFlywayMigrator implements InitializingBean {

    private final Flyway core;
    private final Flyway ext;
    private final Runnable extPreCheck;

    public ShiFlywayMigrator(Flyway core, Flyway ext, Runnable extPreCheck) {
        this.core = core;
        this.ext = ext;
        this.extPreCheck = extPreCheck;
    }

    @Override
    public void afterPropertiesSet() {
        MigrateResult coreResult = core.migrate();
        log.info("核心迁移完成:执行 {} 个脚本,当前版本 {}", coreResult.migrationsExecuted, coreResult.targetSchemaVersion);

        if (ext != null) {
            if (extPreCheck != null) {
                extPreCheck.run();
            }
            MigrateResult extResult = ext.migrate();
            log.info("扩展迁移完成:执行 {} 个脚本,当前版本 {}", extResult.migrationsExecuted, extResult.targetSchemaVersion);
        }
    }
}
