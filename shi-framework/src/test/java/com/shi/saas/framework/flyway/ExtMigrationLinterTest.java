package com.shi.saas.framework.flyway;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ExtMigrationLinterTest {

    private static List<String> lint(String sql) {
        return ExtMigrationLinter.lint(Map.of("V1__test.sql", sql));
    }

    @Test
    void allowsCreatingOwnTablesAndReadingCoreTables() {
        assertThat(lint("""
                CREATE TABLE IF NOT EXISTS `demo_note` (
                  `id` BIGINT NOT NULL,
                  `user_id` BIGINT NOT NULL COMMENT '关联 sys_user.id,仅逻辑引用',
                  PRIMARY KEY (`id`)
                ) COMMENT='引用 sys_user 的备注';
                SELECT u.id FROM sys_user u;
                """)).isEmpty();
    }

    @Test
    void ignoresCoreTableNamesInCommentsAndStringLiterals() {
        assertThat(lint("""
                -- 不会修改 sys_user
                /* alter table sys_role add column x int; */
                INSERT INTO demo_note (id, title) VALUES (1, 'drop table sys_user');
                """)).isEmpty();
    }

    @Test
    void rejectsAlteringCoreTables() {
        assertThat(lint("ALTER TABLE `sys_user` ADD COLUMN nick2 VARCHAR(10)")).hasSize(1);
    }

    @Test
    void rejectsWritingCoreData() {
        assertThat(lint("INSERT INTO sys_menu (id, name) VALUES (9, 'x');")).hasSize(1);
        assertThat(lint("UPDATE sys_role SET name = 'x' WHERE id = 1;")).hasSize(1);
        assertThat(lint("DELETE FROM sys_dept WHERE id = 1;")).hasSize(1);
        assertThat(lint("TRUNCATE TABLE sys_config;")).hasSize(1);
    }

    @Test
    void rejectsCreatingTablesInTheCoreNamespace() {
        assertThat(lint("CREATE TABLE sys_my_extra (id BIGINT);")).hasSize(1);
    }

    @Test
    void rejectsIndexAndTriggerChangesOnCoreTables() {
        assertThat(lint("CREATE INDEX idx_x ON sys_user (username);")).hasSize(1);
        assertThat(lint("DROP TABLE sys_user;")).hasSize(1);
    }

    @Test
    void reportsEachViolationWithScriptName() {
        List<String> violations = ExtMigrationLinter.lint(Map.of(
                "V1__ok.sql", "CREATE TABLE ok_table (id BIGINT);",
                "V2__bad.sql", "DROP TABLE sys_user;"));
        assertThat(violations).singleElement().asString().contains("V2__bad.sql").contains("sys_user");
    }
}
