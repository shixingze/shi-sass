package com.shi.saas.server;

import com.shi.saas.test.MySqlTestDatabase;
import com.shi.saas.test.RedisTestSupport;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * 自动调度:库里启用的任务会被注册并按 cron 触发,停用、修改、删除后在下一个同步周期生效。
 * 同步周期缩短到 1 秒;任务的 cron 每秒一次,但同一个任务最短每 5 秒执行一次(锁的最短持有时间)。
 */
@SpringBootTest(properties = {
        "shi.job.scheduler.sync-interval=PT1S",
        "shi.init-admin.password=InitAdmin-2026a",
        "shi.security.session.cookie-secure=false"
})
class JobSchedulingTest {

    private static final long JOB_ID = 9_100_001L;

    @DynamicPropertySource
    static void infrastructure(DynamicPropertyRegistry registry) {
        MySqlTestDatabase.registerFresh(registry);
        RedisTestSupport.register(registry, "scheduling");
    }

    @BeforeAll
    static void requireInfrastructure() {
        MySqlTestDatabase.assumeAvailable();
        RedisTestSupport.assumeAvailable();
    }

    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    TestRecordingJobHandler recorder;

    @Test
    void enabledJobsFireOnScheduleAndStopWhenDisabledOrDeleted() {
        jdbc.update("""
                INSERT INTO sys_job (id, name, handler, cron_expression, status, lock_at_most_seconds, builtin)
                VALUES (?, 'every-second', ?, '* * * * * *', 0, 60, 0)
                """, JOB_ID, TestRecordingJobHandler.NAME);

        // 新任务被其他(同一库的)节点之外的同步周期发现并触发
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            assertThat(recorder.countFor(JOB_ID)).isGreaterThanOrEqualTo(1);
            assertThat(jdbc.queryForObject(
                    "SELECT COUNT(*) FROM sys_job_log WHERE job_id = ? AND trigger_type = 1 AND status = 1",
                    Integer.class, JOB_ID)).isGreaterThanOrEqualTo(1);
        });

        // 同一个任务最短 5 秒一次,即使 cron 每秒触发
        long afterFirst = recorder.countFor(JOB_ID);
        await().atMost(Duration.ofSeconds(20)).until(() -> recorder.countFor(JOB_ID) > afterFirst);

        // 停用:最迟一个同步周期后不再触发(正在持有的锁最多再放行一次)
        jdbc.update("UPDATE sys_job SET status = 1, version = version + 1 WHERE id = ?", JOB_ID);
        await().pollDelay(Duration.ofSeconds(3)).atMost(Duration.ofSeconds(10)).until(() -> true);
        long afterDisable = recorder.countFor(JOB_ID);
        await().pollDelay(Duration.ofSeconds(8)).atMost(Duration.ofSeconds(15)).until(() -> true);
        assertThat(recorder.countFor(JOB_ID)).as("停用之后不再触发").isEqualTo(afterDisable);

        // 重新启用后恢复
        jdbc.update("UPDATE sys_job SET status = 0, version = version + 1 WHERE id = ?", JOB_ID);
        await().atMost(Duration.ofSeconds(20)).until(() -> recorder.countFor(JOB_ID) > afterDisable);

        // 逻辑删除后停止
        jdbc.update("UPDATE sys_job SET deleted = id, version = version + 1 WHERE id = ?", JOB_ID);
        await().pollDelay(Duration.ofSeconds(3)).atMost(Duration.ofSeconds(10)).until(() -> true);
        long afterDelete = recorder.countFor(JOB_ID);
        await().pollDelay(Duration.ofSeconds(8)).atMost(Duration.ofSeconds(15)).until(() -> true);
        assertThat(recorder.countFor(JOB_ID)).as("删除之后不再触发").isEqualTo(afterDelete);
    }
}
