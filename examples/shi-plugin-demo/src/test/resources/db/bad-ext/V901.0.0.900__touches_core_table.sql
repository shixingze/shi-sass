-- 故意违规的扩展脚本:用于验证 ExtMigrationLinter 能拦住"插件动核心表"。
-- 这个目录只在测试里通过 shi.flyway.ext.locations 指向,正常启动不会加载。
ALTER TABLE `sys_user` ADD COLUMN `plugin_bad_column` VARCHAR(10) NULL;
