package com.shi.saas.server;

import com.fasterxml.jackson.databind.JsonNode;
import com.shi.saas.framework.job.JobContext;
import com.shi.saas.framework.job.JobExecutor;
import com.shi.saas.framework.job.JobRunner.Outcome;
import com.shi.saas.module.system.service.JobLogCleanupHandler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * 定时任务管理:内置任务、保存时校验、手动执行与执行日志、平台专属、日志清理。
 * 自动调度已在测试里关闭(见 {@link AdminTestBase}),调度本身由 {@link JobSchedulingTest} 验证。
 */
class JobAdminTest extends AdminTestBase {

    private static final String JOBS = "/api/v1/system/jobs";
    private static final String CRON = "0 0 3 * * *";
    private static final AtomicInteger NAMES = new AtomicInteger();

    @Autowired
    JobExecutor executor;
    @Autowired
    JobLogCleanupHandler cleanup;
    @Autowired
    TestRecordingJobHandler recorder;

    private static String uniqueName() {
        return "job-" + NAMES.incrementAndGet();
    }

    private long createJob(TestHttp http, String name, String params) {
        TestHttp.Response r = http.post(JOBS, body("name", name, "handler", TestRecordingJobHandler.NAME,
                "params", params, "cronExpression", CRON));
        assertThat(r.status()).as(r.body()).isEqualTo(200);
        return idOf(r, "data.id");
    }

    private JsonNode logOf(long jobId) {
        TestHttp.Response r = platform("boss").get(JOBS + "/logs?jobId=" + jobId);
        assertThat(r.status()).as(r.body()).isEqualTo(200);
        return r.json().path("data").path("records");
    }

    // ------------------------------------------------------------------ 内置任务与元数据

    @Test
    void builtInJobsAreSeededAndHandlersAreListed() {
        TestHttp boss = platform("boss");

        TestHttp.Response page = boss.get(JOBS + "?size=100");
        assertThat(page.status()).as(page.body()).isEqualTo(200);
        assertThat(texts(page, "data.records", "handler")).contains("tenant.expiry-sweep", "job.log-cleanup");
        JsonNode sweep = null;
        for (JsonNode job : page.json().path("data").path("records")) {
            if ("tenant.expiry-sweep".equals(job.path("handler").asText())) {
                sweep = job;
            }
        }
        assertThat(sweep).isNotNull();
        assertThat(sweep.path("builtin").asInt()).isEqualTo(1);
        assertThat(sweep.path("cronExpression").asText()).isEqualTo("0 * * * * *");
        assertThat(sweep.path("nextRunAt").isNull()).as("启用的任务有下一次触发时间").isFalse();

        TestHttp.Response meta = boss.get(JOBS + "/meta");
        assertThat(meta.status()).isEqualTo(200);
        assertThat(meta.json().path("data").path("timezone").asText()).isEqualTo("UTC");
        assertThat(texts(meta, "data.handlers", "name"))
                .contains("tenant.expiry-sweep", "job.log-cleanup", TestRecordingJobHandler.NAME);
    }

    // ------------------------------------------------------------------ 新增 / 修改

    @Test
    void createValidatesHandlerCronParamsAndName() {
        TestHttp boss = platform("boss");

        assertThat(boss.post(JOBS, body("name", uniqueName(), "handler", "no.such.handler", "cronExpression", CRON)).status())
                .as("处理器必须已注册").isEqualTo(400);
        TestHttp.Response fiveFields = boss.post(JOBS, body("name", uniqueName(), "handler", TestRecordingJobHandler.NAME,
                "cronExpression", "* * * * *"));
        assertThat(fiveFields.status()).as("cron 必须 6 位").isEqualTo(400);
        assertThat(boss.post(JOBS, body("name", uniqueName(), "handler", TestRecordingJobHandler.NAME,
                "cronExpression", "not a cron")).status()).isEqualTo(400);
        TestHttp.Response badParams = boss.post(JOBS, body("name", uniqueName(), "handler", TestRecordingJobHandler.NAME,
                "params", "bad", "cronExpression", CRON));
        assertThat(badParams.status()).as("参数由处理器校验").isEqualTo(400);
        assertThat(badParams.json().path("message").asText()).contains("参数不能是 bad");
        assertThat(boss.post(JOBS, body("name", uniqueName(), "handler", "job.log-cleanup", "params", "abc",
                "cronExpression", CRON)).status()).as("日志清理的参数必须是整数").isEqualTo(400);
        assertThat(boss.post(JOBS, body("name", uniqueName(), "handler", TestRecordingJobHandler.NAME,
                "cronExpression", CRON, "lockAtMostSeconds", 5)).status()).as("锁时长下限 10 秒").isEqualTo(400);

        String name = uniqueName();
        TestHttp.Response ok = boss.post(JOBS, body("name", name, "handler", TestRecordingJobHandler.NAME, "cronExpression", CRON));
        assertThat(ok.status()).as(ok.body()).isEqualTo(200);
        JsonNode data = ok.json().path("data");
        assertThat(data.path("status").asInt()).as("新任务默认启用").isEqualTo(0);
        assertThat(data.path("builtin").asInt()).isEqualTo(0);
        assertThat(data.path("lockAtMostSeconds").asInt()).as("默认 300 秒").isEqualTo(300);
        assertThat(data.path("nextRunAt").isNull()).isFalse();

        assertThat(boss.post(JOBS, body("name", name, "handler", TestRecordingJobHandler.NAME, "cronExpression", CRON)).status())
                .as("名称唯一").isEqualTo(409);
        assertThat(count("SELECT COUNT(*) FROM sys_audit_log WHERE tenant_id = 1 AND biz_type = 'job' AND biz_id = ? AND op_type = 1",
                data.path("id").asText())).as("新增被审计").isEqualTo(1);
    }

    @Test
    void updateChangesCronParamsAndRemarkButNeverTheHandler() {
        TestHttp boss = platform("boss");
        long id = createJob(boss, uniqueName(), "p1");

        TestHttp.Response r = boss.put(JOBS + "/" + id, body("cronExpression", "0 0 4 * * *", "params", "p2",
                "remark", "改过", "lockAtMostSeconds", 60, "handler", "job.log-cleanup"));
        assertThat(r.status()).as(r.body()).isEqualTo(200);
        assertThat(r.json().path("data").path("cronExpression").asText()).isEqualTo("0 0 4 * * *");
        assertThat(r.json().path("data").path("params").asText()).isEqualTo("p2");
        assertThat(r.json().path("data").path("lockAtMostSeconds").asInt()).isEqualTo(60);
        assertThat(r.json().path("data").path("handler").asText()).as("处理器创建后不可修改").isEqualTo(TestRecordingJobHandler.NAME);

        assertThat(boss.put(JOBS + "/" + id, body("cronExpression", "bad")).status()).isEqualTo(400);
        assertThat(boss.put(JOBS + "/" + id, body("params", "bad")).status()).as("修改时同样校验参数").isEqualTo(400);

        TestHttp.Response cleared = boss.put(JOBS + "/" + id, body("params", ""));
        assertThat(cleared.status()).isEqualTo(200);
        assertThat(cleared.json().path("data").path("params").asText()).isEmpty();
        assertThat(boss.put(JOBS + "/" + 987654321L, body("remark", "x")).status()).isEqualTo(404);
    }

    // ------------------------------------------------------------------ 手动执行与日志

    @Test
    void manualRunExecutesTheHandlerAndRecordsASuccessfulLog() {
        TestHttp boss = platform("boss");
        long id = createJob(boss, uniqueName(), "hello");

        assertThat(boss.post(JOBS + "/" + id + "/run", null).status()).isEqualTo(200);

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
            JsonNode logs = logOf(id);
            assertThat(logs).hasSize(1);
            JsonNode entry = logs.get(0);
            assertThat(entry.path("status").asInt()).as(entry.toString()).isEqualTo(1);
            assertThat(entry.path("triggerType").asInt()).as("手动触发").isEqualTo(2);
            assertThat(entry.path("triggeredBy").asText()).isEqualTo(String.valueOf(boss()));
            assertThat(entry.path("durationMs").isNull()).isFalse();
            assertThat(entry.path("node").asText()).isNotBlank();
        });
        List<JobContext> calls = recorder.calls().stream().filter(c -> c.jobId() == id).toList();
        assertThat(calls).hasSize(1);
        assertThat(calls.get(0).params()).isEqualTo("hello");
        assertThat(calls.get(0).manual()).isTrue();

        JsonNode job = boss.get(JOBS + "/" + id).json().path("data");
        assertThat(job.path("lastStatus").asInt()).isEqualTo(1);
        assertThat(job.path("lastRunAt").isNull()).isFalse();
        assertThat(count("SELECT COUNT(*) FROM sys_audit_log WHERE tenant_id = 1 AND biz_type = 'job' AND biz_id = ? AND action = '立即执行任务'",
                String.valueOf(id))).as("手动执行被审计").isEqualTo(1);
    }

    @Test
    void aFailingHandlerIsRecordedAsFailedWithItsMessageAndDoesNotEscape() {
        TestHttp boss = platform("boss");
        long id = createJob(boss, uniqueName(), "fail");

        assertThat(boss.post(JOBS + "/" + id + "/run", null).status()).isEqualTo(200);

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
            JsonNode logs = logOf(id);
            assertThat(logs).hasSize(1);
            assertThat(logs.get(0).path("status").asInt()).isEqualTo(2);
            assertThat(logs.get(0).path("message").asText()).contains("IllegalStateException").contains("故意失败");
        });
        assertThat(boss.get(JOBS + "/" + id).json().path("data").path("lastStatus").asInt()).isEqualTo(2);
    }

    @Test
    void manualRunIsRejectedWhileTheJobIsStillRunning() {
        TestHttp boss = platform("boss");
        long id = createJob(boss, uniqueName(), null);
        jdbc.update("""
                INSERT INTO sys_job_log (id, job_id, job_name, handler, trigger_type, status, started_at)
                VALUES (?, ?, 'x', ?, 1, 0, UTC_TIMESTAMP(3))
                """, 7_700_000L + id % 1000, id, TestRecordingJobHandler.NAME);

        TestHttp.Response r = boss.post(JOBS + "/" + id + "/run", null);
        assertThat(r.status()).as(r.body()).isEqualTo(409);
        assertThat(recorder.countFor(id)).isZero();
        assertThat(boss.post(JOBS + "/" + 987654321L + "/run", null).status()).isEqualTo(404);
    }

    @Test
    void scheduledRunsSkipDisabledJobsWhileManualRunsStillWork() {
        TestHttp boss = platform("boss");
        long id = createJob(boss, uniqueName(), null);

        TestHttp.Response disabled = boss.put(JOBS + "/" + id + "/status", body("status", 1));
        assertThat(disabled.status()).as(disabled.body()).isEqualTo(200);
        // 空值字段不序列化(non_null)
        assertThat(disabled.json().path("data").path("nextRunAt").isMissingNode()).as("停用后没有下一次触发时间").isTrue();

        assertThat(executor.execute(id, false, null)).as("定时触发遇到停用的任务").isEqualTo(Outcome.SKIPPED);
        assertThat(recorder.countFor(id)).isZero();
        assertThat(logOf(id)).isEmpty();

        assertThat(executor.execute(id, true, null)).as("手动执行不受停用影响").isEqualTo(Outcome.SUCCESS);
        assertThat(recorder.countFor(id)).isEqualTo(1);

        boss.put(JOBS + "/" + id + "/status", body("status", 0));
        assertThat(executor.execute(id, false, null)).isEqualTo(Outcome.SUCCESS);
        assertThat(logOf(id)).hasSize(2);
        assertThat(logOf(id).get(0).path("triggerType").asInt()).as("最新一条是定时触发").isEqualTo(1);

        assertThat(boss.put(JOBS + "/" + id + "/status", body("status", 2)).status()).isEqualTo(400);
    }

    @Test
    void logsCanBeFilteredByJobAndStatus() {
        TestHttp boss = platform("boss");
        long ok = createJob(boss, uniqueName(), null);
        long bad = createJob(boss, uniqueName(), "fail");
        executor.execute(ok, true, null);
        executor.execute(bad, true, null);

        assertThat(texts(boss.get(JOBS + "/logs?jobId=" + ok), "data.records", "jobId")).containsExactly(String.valueOf(ok));
        TestHttp.Response failed = boss.get(JOBS + "/logs?status=2&size=200");
        assertThat(texts(failed, "data.records", "jobId")).contains(String.valueOf(bad)).doesNotContain(String.valueOf(ok));
        assertThat(boss.get(JOBS + "/logs?status=9").status()).isEqualTo(400);
    }

    // ------------------------------------------------------------------ 删除与平台专属

    @Test
    void builtInJobsCannotBeDeletedButCustomOnesCan() {
        TestHttp boss = platform("boss");
        TestHttp.Response builtIn = boss.delete(JOBS + "/1");
        assertThat(builtIn.status()).isEqualTo(403);
        assertThat(builtIn.json().path("message").asText()).contains("内置");
        assertThat(count("SELECT COUNT(*) FROM sys_job WHERE id = 1 AND deleted = 0")).isEqualTo(1);

        long id = createJob(boss, uniqueName(), null);
        assertThat(boss.delete(JOBS + "/" + id).status()).isEqualTo(200);
        assertThat(boss.get(JOBS + "/" + id).status()).isEqualTo(404);
        assertThat(executor.execute(id, true, null)).as("已删除的任务不会被执行").isEqualTo(Outcome.SKIPPED);
    }

    @Test
    void jobManagementIsPlatformOnly() {
        TestHttp boss = platform("boss");
        assertThat(boss.get(JOBS).status()).as("平台管理员可以").isEqualTo(200);

        TestHttp tenantAdmin = loginAs("t10", "t10admin");
        assertThat(tenantAdmin.get(JOBS).status()).as("普通租户没有该权限点").isEqualTo(403);
        assertThat(tenantAdmin.get(JOBS + "/logs").status()).isEqualTo(403);
        assertThat(tenantAdmin.post(JOBS + "/1/run", null).status()).isEqualTo(403);

        for (long menu : new long[]{1010, 1901, 1902, 1903, 1904, 1905, 1906}) {
            TestHttp.Response r = boss.post("/api/v1/system/tenant-packages",
                    body("name", "pkg-job-" + menu, "menuIds", List.of(1001, menu)));
            assertThat(r.status()).as("平台专属菜单 %d", menu).isEqualTo(400);
            assertThat(r.json().path("message").asText()).contains("平台专属");
        }
    }

    // ------------------------------------------------------------------ 日志清理

    @Test
    void logCleanupDeletesExpiredRowsAbortsStaleRunningOnesAndKeepsTheRest() {
        long base = 7_800_000L;
        insertLog(base + 1, "UTC_TIMESTAMP(3) - INTERVAL 40 DAY", 1);   // 过期
        insertLog(base + 2, "UTC_TIMESTAMP(3) - INTERVAL 5 DAY", 1);    // 保留
        insertLog(base + 3, "UTC_TIMESTAMP(3) - INTERVAL 3 HOUR", 0);   // 早已中断的"运行中"
        insertLog(base + 4, "UTC_TIMESTAMP(3) - INTERVAL 1 MINUTE", 0); // 正在运行,不能动

        cleanup.execute(new JobContext(2, null, false));

        assertThat(count("SELECT COUNT(*) FROM sys_job_log WHERE id = ?", base + 1)).as("过期记录被物理删除").isZero();
        assertThat(count("SELECT COUNT(*) FROM sys_job_log WHERE id = ?", base + 2)).isEqualTo(1);
        var aborted = row("SELECT status, finished_at, message FROM sys_job_log WHERE id = ?", base + 3);
        assertThat(((Number) aborted.get("status")).intValue()).as("中断的运行记录被结束").isEqualTo(2);
        assertThat(aborted.get("finished_at")).isNotNull();
        assertThat((String) aborted.get("message")).contains("中断");
        assertThat(((Number) row("SELECT status FROM sys_job_log WHERE id = ?", base + 4).get("status")).intValue())
                .as("刚开始的运行不受影响").isEqualTo(0);

        cleanup.execute(new JobContext(2, "3", false));
        assertThat(count("SELECT COUNT(*) FROM sys_job_log WHERE id = ?", base + 2)).as("参数指定 3 天保留期").isZero();
    }

    private void insertLog(long id, String startedAtExpr, int status) {
        jdbc.update("INSERT INTO sys_job_log (id, job_id, job_name, handler, trigger_type, status, started_at) "
                + "VALUES (?, 2, 'cleanup-test', 'job.log-cleanup', 1, ?, " + startedAtExpr + ")", id, status);
    }

    private long boss() {
        return boss;
    }
}
