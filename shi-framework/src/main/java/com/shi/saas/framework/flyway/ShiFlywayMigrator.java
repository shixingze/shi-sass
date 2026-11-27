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
    private final boolean repairOnStartup;

    public ShiFlywayMigrator(Flyway core, Flyway ext, Runnable extPreCheck, boolean repairOnStartup) {
        this.core = core;
        this.ext = ext;
        this.extPreCheck = extPreCheck;
        this.repairOnStartup = repairOnStartup;
    }

    @Override
    public void afterPropertiesSet() {
        repair(core, "核心");

        MigrateResult coreResult = core.migrate();
        log.info("核心迁移完成:执行 {} 个脚本,当前版本 {}", coreResult.migrationsExecuted, coreResult.targetSchemaVersion);

        if (ext != null) {
            if (extPreCheck != null) {
                extPreCheck.run();
            }
            repair(ext, "扩展");

            MigrateResult extResult = ext.migrate();
            log.info("扩展迁移完成:执行 {} 个脚本,当前版本 {}", extResult.migrationsExecuted, extResult.targetSchemaVersion);
        }
    }

    /**
     * 按本地脚本重算历史表里已执行脚本的校验和(只改 flyway_schema_history,不执行业务 SQL)。
     * 用于"已执行的迁移脚本被有意修改"导致 checksum mismatch 的场景。
     * 失败只告警:紧随其后的 migrate 会给出更明确的错误;扩展历史表首次启动时尚不存在,也只能跳过。
     */
    private void repair(Flyway flyway, String label) {
        if (!repairOnStartup) {
            return;
        }
        try {
            flyway.repair();
            log.warn("{}迁移已执行 repair:历史表校验和按本地脚本重算,请确认脚本改动是有意的", label);
        } catch (RuntimeException e) {
            log.warn("{}迁移 repair 未执行:{}(若紧随其后仍校验失败,说明问题不是 checksum)", label, e.getMessage());
        }
    }
}
