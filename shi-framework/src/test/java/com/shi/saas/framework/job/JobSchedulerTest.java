package com.shi.saas.framework.job;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.Trigger;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ScheduledFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JobSchedulerTest {

    private final TaskScheduler taskScheduler = mock(TaskScheduler.class);
    private final List<ScheduledFuture<?>> futures = new ArrayList<>();
    private final List<JobDefinition> enabled = new ArrayList<>();
    private final JobStore store = new JobStore() {
        @Override
        public List<JobDefinition> findEnabled() {
            return List.copyOf(enabled);
        }

        @Override
        public Optional<JobDefinition> find(long id) {
            return enabled.stream().filter(j -> j.id() == id).findFirst();
        }

        @Override
        public JobRun start(JobDefinition job, boolean manual, Long operatorId, String node) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void finish(JobDefinition job, JobRun run, boolean success, String message, int durationMs) {
            throw new UnsupportedOperationException();
        }
    };
    private final JobExecutor executor = new JobExecutor(new JobRunner(config -> Optional.empty()),
            new JobHandlerRegistry(List.of()), store);
    private final JobScheduler scheduler = new JobScheduler(taskScheduler, store, executor, true, ZoneId.of("UTC"),
            Duration.ofSeconds(30));

    JobSchedulerTest() {
        when(taskScheduler.schedule(any(Runnable.class), any(Trigger.class))).thenAnswer(inv -> {
            ScheduledFuture<?> future = mock(ScheduledFuture.class);
            futures.add(future);
            return future;
        });
    }

    private static JobDefinition job(long id, String cron, int version) {
        return new JobDefinition(id, "job-" + id, "h", null, cron, true, 60, version);
    }

    @Test
    void registersEnabledJobsOnceAndIgnoresUnchangedOnes() {
        enabled.add(job(1, "0 * * * * *", 0));

        scheduler.sync();
        scheduler.sync();

        verify(taskScheduler, org.mockito.Mockito.times(1)).schedule(any(Runnable.class), any(Trigger.class));
    }

    @Test
    void aChangedVersionCancelsTheOldRegistrationAndRegistersAgain() {
        enabled.add(job(1, "0 * * * * *", 0));
        scheduler.sync();

        enabled.set(0, job(1, "0 0 * * * *", 1));
        scheduler.sync();

        verify(futures.get(0)).cancel(false);
        assertThat(futures).hasSize(2);
        verify(futures.get(1), never()).cancel(false);
    }

    @Test
    void disabledOrDeletedJobsAreCancelled() {
        enabled.add(job(1, "0 * * * * *", 0));
        enabled.add(job(2, "0 * * * * *", 0));
        scheduler.sync();

        enabled.remove(0); // 1 被停用或删除
        scheduler.sync();

        verify(futures.get(0)).cancel(false);
        verify(futures.get(1), never()).cancel(false);
    }

    @Test
    void anInvalidCronSkipsOnlyThatJob() {
        enabled.add(job(1, "not a cron", 0));
        enabled.add(job(2, "0 * * * * *", 0));

        scheduler.sync();

        ArgumentCaptor<Trigger> trigger = ArgumentCaptor.forClass(Trigger.class);
        verify(taskScheduler).schedule(any(Runnable.class), trigger.capture());
        assertThat(futures).hasSize(1);
    }

    @Test
    void stopCancelsEverything() {
        enabled.add(job(1, "0 * * * * *", 0));
        scheduler.sync();

        scheduler.stop();

        verify(futures.get(0)).cancel(false);
    }

    @Test
    void doesNothingWhenDisabledOrWithoutAStore() {
        new JobScheduler(taskScheduler, store, executor, false, ZoneId.of("UTC"), Duration.ofSeconds(30)).start();
        new JobScheduler(taskScheduler, null, executor, true, ZoneId.of("UTC"), Duration.ofSeconds(30)).start();

        verify(taskScheduler, never()).schedule(any(Runnable.class), any(Trigger.class));
        verify(taskScheduler, never()).scheduleWithFixedDelay(any(Runnable.class), any(Instant.class), any(Duration.class));
    }

    @Test
    void computesTheNextRunInUtcAndRejectsInvalidCron() {
        assertThat(scheduler.nextRun("0 * * * * *")).isPresent();
        assertThat(scheduler.nextRun("bad")).isEmpty();
    }
}
