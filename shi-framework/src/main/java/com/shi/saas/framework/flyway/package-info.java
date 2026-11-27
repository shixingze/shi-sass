/**
 * 数据库迁移:核心与扩展两套互相独立的 Flyway。
 *
 * <p>核心脚本位于 {@code classpath:db/migration},历史表 {@code flyway_schema_history},由核心版本控制;
 * 扩展脚本位于 {@code classpath:db/migration-ext},历史表 {@code flyway_schema_history_ext},由使用者或插件控制。
 * 执行顺序固定为<b>先核心、后扩展</b>。
 *
 * <p>{@code ExtMigrationLinter} 在扩展脚本触碰 {@code sys_} 表时直接让应用启动失败——插件绕过权限模型
 * 改核心表,会在下一次核心升级时炸,必须当场拦住。
 * 迁移账号(DDL)可与运行账号(仅 DML)分离,见 {@code shi.flyway.*}。
 *
 * <p>依赖方向:本包<b>不依赖</b>其他 framework 包。
 */
package com.shi.saas.framework.flyway;
