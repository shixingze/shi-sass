package com.shi.saas.framework.job;

import com.shi.saas.framework.job.JobRunner.Outcome;
import net.javacrumbs.shedlock.core.SimpleLock;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class JobExecutorTest {

    /** 内存里的 JobStore:记录每次 start / finish。 */
    private static class MemoryStore implements JobStore {
        final Map<Long, JobDefinition> jobs = new HashMap<>();
        final List<String> events = new ArrayList<>();
        String lastMessage;
        Long lastOperator;
        String lastNode;

        @Override
        public List<JobDefinition> findEnabled() {
            return jobs.values().stream().filter(JobDefinition::enabled).toList();
        }

        @Override
        public Optional<JobDefinition> find(long id) {
            return Optional.ofNullable(jobs.get(id));
        }

        @Override
        public JobRun start(JobDefinition job, boolean manual, Long operatorId, String node) {
            events.add("start:" + job.id() + (manual ? ":manual" : ":schedule"));
            lastOperator = operatorId;
            lastNode = node;
            return new JobRun(900 + job.id(), LocalDateTime.now());
        }

        @Override
        public void finish(JobDefinition job, JobRun run, boolean success, String message, int durationMs) {
            events.add("finish:" + job.id() + (success ? ":ok" : ":fail"));
            lastMessage = message;
        }
    }

    private static JobDefinition job(long id, String handler, boolean enabled, String params) {
        return new JobDefinition(id, "job-" + id, handler, params, "0 * * * * *", enabled, 60, 0);
    }

    private static JobHandler handler(String name, java.util.function.Consumer<JobContext> body) {
        return new JobHandler() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public String description() {
                return name;
            }

            @Override
            public void execute(JobContext context) {
                body.accept(context);
            }
        };
    }

    private final MemoryStore store = new MemoryStore();
    private final List<JobContext> seen = new ArrayList<>();
    private final JobHandlerRegistry registry = new JobHandlerRegistry(List.of(
            handler("ok", seen::add),
            handler("boom", c -> {
                throw new IllegalStateException("炸了");
            })));
    private final JobRunner runner = new JobRunner(config -> Optional.of((SimpleLock) () -> {
    }));
    private final JobExecutor executor = new JobExecutor(runner, registry, store);

    @Test
    void runsTheHandlerAndRecordsStartAndSuccess() {
        store.jobs.put(1L, job(1, "ok", true, "p"));

        assertThat(executor.execute(1, false, null)).isEqualTo(Outcome.SUCCESS);

        assertThat(store.events).containsExactly("start:1:schedule", "finish:1:ok");
        assertThat(seen).singleElement().satisfies(c -> {
            assertThat(c.jobId()).isEqualTo(1);
            assertThat(c.params()).isEqualTo("p");
            assertThat(c.manual()).isFalse();
        });
        assertThat(store.lastNode).isNotBlank();
    }

    @Test
    void aFailingHandlerIsRecordedWithItsMessageAndDoesNotEscape() {
        store.jobs.put(2L, job(2, "boom", true, null));

        assertThat(executor.execute(2, false, null)).isEqualTo(Outcome.FAILED);

        assertThat(store.events).containsExactly("start:2:schedule", "finish:2:fail");
        assertThat(store.lastMessage).contains("IllegalStateException").contains("炸了");
    }

    @Test
    void anUnregisteredHandlerIsRecordedAsFailed() {
        store.jobs.put(3L, job(3, "gone", true, null));

        assertThat(executor.execute(3, false, null)).isEqualTo(Outcome.FAILED);

        assertThat(store.lastMessage).contains("处理器未注册");
    }

    @Test
    void scheduledRunsSkipDisabledAndMissingJobsButManualRunsDoNot() {
        store.jobs.put(4L, job(4, "ok", false, null));

        assertThat(executor.execute(4, false, null)).isEqualTo(Outcome.SKIPPED);
        assertThat(executor.execute(404, true, null)).as("不存在的任务").isEqualTo(Outcome.SKIPPED);
        assertThat(store.events).isEmpty();

        assertThat(executor.execute(4, true, 7L)).isEqualTo(Outcome.SUCCESS);
        assertThat(store.lastOperator).isEqualTo(7L);
        assertThat(seen.get(0).manual()).isTrue();
    }

    @Test
    void anOccupiedLockSkipsSilentlyWithoutRecording() {
        store.jobs.put(5L, job(5, "ok", true, null));
        JobExecutor locked = new JobExecutor(new JobRunner(config -> Optional.empty()), registry, store);

        assertThat(locked.execute(5, false, null)).isEqualTo(Outcome.SKIPPED);

        assertThat(store.events).isEmpty();
        assertThat(seen).isEmpty();
    }

    @Test
    void aFailureWhileRecordingTheResultDoesNotTurnSuccessIntoFailure() {
        MemoryStore flaky = new MemoryStore() {
            @Override
            public void finish(JobDefinition job, JobRun run, boolean success, String message, int durationMs) {
                throw new IllegalStateException("db down");
            }
        };
        flaky.jobs.put(6L, job(6, "ok", true, null));

        assertThat(new JobExecutor(runner, registry, flaky).execute(6, false, null)).isEqualTo(Outcome.SUCCESS);
        assertThat(seen).hasSize(1);
    }

    @Test
    void withoutAStoreEverythingIsSkipped() {
        assertThat(new JobExecutor(runner, registry, null).execute(1, true, null)).isEqualTo(Outcome.SKIPPED);
    }
}
