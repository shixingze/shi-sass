package com.shi.saas.framework.job;

import com.shi.saas.framework.job.JobRunner.Outcome;
import com.shi.saas.framework.tenant.TenantContext;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.core.SimpleLock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JobRunnerTest {

    private static final Duration LOCK = Duration.ofMinutes(1);

    /** 进程内的锁:同名锁被占用时拿不到,行为与 Redis 锁一致。 */
    private final Set<String> held = ConcurrentHashMap.newKeySet();
    private final LockProvider provider = config -> held.add(config.getName())
            ? Optional.of((SimpleLock) () -> held.remove(config.getName()))
            : Optional.empty();
    private final JobRunner jobs = new JobRunner(provider);

    @AfterEach
    void cleanup() {
        TenantContext.clear();
    }

    @Test
    void runsTaskAndReleasesLock() {
        AtomicInteger runs = new AtomicInteger();

        assertThat(jobs.run("a", LOCK, runs::incrementAndGet)).isEqualTo(Outcome.SUCCESS);
        // 正常结束后立即释放:下一轮可以再次执行,不必等 lockAtMostFor
        assertThat(jobs.run("a", LOCK, runs::incrementAndGet)).isEqualTo(Outcome.SUCCESS);

        assertThat(runs).hasValue(2);
        assertThat(held).isEmpty();
    }

    @Test
    void skipsWhenAnotherNodeHoldsTheLock() {
        held.add("a");
        AtomicInteger runs = new AtomicInteger();

        assertThat(jobs.run("a", LOCK, runs::incrementAndGet)).isEqualTo(Outcome.SKIPPED);

        assertThat(runs).hasValue(0);
        // 别人的锁不能被我们释放
        assertThat(held).containsExactly("a");
    }

    @Test
    void differentJobsDoNotBlockEachOther() {
        held.add("a");

        assertThat(jobs.run("b", LOCK, () -> {
        })).isEqualTo(Outcome.SUCCESS);
    }

    @Test
    void taskFailureIsSwallowedAndLockReleased() {
        Outcome outcome = jobs.run("a", LOCK, () -> {
            throw new IllegalStateException("boom");
        });

        assertThat(outcome).isEqualTo(Outcome.FAILED);
        assertThat(held).isEmpty();
    }

    @Test
    void lockProviderFailureDoesNotEscape() {
        JobRunner broken = new JobRunner(config -> {
            throw new IllegalStateException("redis down");
        });

        assertThat(broken.run("a", LOCK, () -> {
        })).isEqualTo(Outcome.FAILED);
    }

    @Test
    void passesLockDurationsToTheProvider() {
        List<net.javacrumbs.shedlock.core.LockConfiguration> seen = new ArrayList<>();
        JobRunner capturing = new JobRunner(config -> {
            seen.add(config);
            return Optional.of((SimpleLock) () -> {
            });
        });

        capturing.run("a", Duration.ofMinutes(5), () -> {
        });
        capturing.run("b", Duration.ofMinutes(5), Duration.ofSeconds(5), () -> {
        });

        assertThat(seen).hasSize(2);
        assertThat(seen.get(0).getLockAtMostFor()).isEqualTo(Duration.ofMinutes(5));
        assertThat(seen.get(0).getLockAtLeastFor()).as("默认没有最短持有时间").isEqualTo(Duration.ZERO);
        assertThat(seen.get(1).getLockAtLeastFor()).isEqualTo(Duration.ofSeconds(5));
    }

    @Test
    void rejectsBlankName() {
        assertThatThrownBy(() -> jobs.run(" ", LOCK, () -> {
        })).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void runsEachTenantInItsOwnContextAndRestoresAfterwards() {
        List<String> seen = new ArrayList<>();

        Outcome outcome = jobs.runForTenants("t", LOCK, List.of(1L, 2L),
                id -> seen.add(id + ":" + TenantContext.require()));

        assertThat(outcome).isEqualTo(Outcome.SUCCESS);
        assertThat(seen).containsExactly("1:1", "2:2");
        assertThat(TenantContext.current()).isEmpty();
    }

    @Test
    void oneTenantFailingDoesNotStopTheOthers() {
        List<Long> done = new ArrayList<>();

        Outcome outcome = jobs.runForTenants("t", LOCK, List.of(1L, 2L, 3L), id -> {
            if (id == 2) {
                throw new IllegalStateException("tenant 2 broken");
            }
            done.add(id);
        });

        assertThat(done).containsExactly(1L, 3L);
        assertThat(outcome).isEqualTo(Outcome.FAILED);
        assertThat(held).isEmpty();
    }

    @Test
    void tenantRunSkippedWhenLockHeldReportsSkippedNotFailed() {
        held.add("t");

        assertThat(jobs.runForTenants("t", LOCK, List.of(1L), id -> {
        })).isEqualTo(Outcome.SKIPPED);
    }
}
