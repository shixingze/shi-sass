package com.shi.saas.framework.securitycheck;

import com.shi.saas.framework.security.SecurityProperties;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SecurityCheckServiceTest {

    private static SecurityCheck check(String id, Severity severity, CheckResult result) {
        return SecurityCheck.of(id, "检查 " + id, severity, c -> result);
    }

    private static SecurityCheckService service(SecurityCheck... checks) {
        return new SecurityCheckService(List.of(() -> List.of(checks)), new MockEnvironment(), new SecurityProperties());
    }

    @Test
    void reportOrdersFailuresFirstThenWarningsThenPassesBySeverityThenId() {
        SecurityCheckReport report = service(
                check("b-pass", Severity.CRITICAL, CheckResult.pass("ok")),
                check("a-warn-low", Severity.LOW, CheckResult.warn("w", "fix")),
                check("c-fail-medium", Severity.MEDIUM, CheckResult.fail("f", "fix")),
                check("d-fail-high", Severity.HIGH, CheckResult.fail("f", "fix")),
                check("e-warn-high", Severity.HIGH, CheckResult.warn("w", "fix")),
                check("a-pass", Severity.CRITICAL, CheckResult.pass("ok"))).run();

        assertThat(report.items()).extracting(SecurityCheckReport.Item::id)
                .containsExactly("d-fail-high", "c-fail-medium", "e-warn-high", "a-warn-low", "a-pass", "b-pass");
        assertThat(report.summary()).isEqualTo(new SecurityCheckReport.Summary(6, 2, 2, 2));
        assertThat(report.ranAt()).isNotNull();
        assertThat(report.durationMs()).isGreaterThanOrEqualTo(0);
    }

    @Test
    void aThrowingCheckIsReportedAsAFailureWithoutLeakingTheExceptionMessage() {
        SecurityCheck boom = SecurityCheck.of("boom", "会炸", Severity.HIGH, c -> {
            throw new IllegalStateException("jdbc:mysql://secret-host/db?password=hunter2");
        });
        SecurityCheckReport report = service(boom, check("fine", Severity.LOW, CheckResult.pass("ok"))).run();

        SecurityCheckReport.Item item = report.items().get(0);
        assertThat(item.id()).isEqualTo("boom");
        assertThat(item.status()).isEqualTo(Status.FAIL);
        assertThat(item.message()).contains("IllegalStateException").doesNotContain("hunter2").doesNotContain("secret-host");
        assertThat(report.summary().passed()).as("其他检查项不受影响").isEqualTo(1);
    }

    @Test
    void aCheckReturningNullIsAFailureToo() {
        SecurityCheckReport report = service(SecurityCheck.of("nothing", "空", Severity.LOW, c -> null)).run();
        assertThat(report.items().get(0).status()).isEqualTo(Status.FAIL);
    }

    @Test
    void checksFromSeveralContributorsAreAllRunInTheCallingThread() {
        List<String> threads = new ArrayList<>();
        SecurityCheck one = SecurityCheck.of("one", "1", Severity.LOW, c -> {
            threads.add(Thread.currentThread().getName());
            return CheckResult.pass("ok");
        });
        SecurityCheck two = SecurityCheck.of("two", "2", Severity.LOW, c -> {
            threads.add(Thread.currentThread().getName());
            return CheckResult.pass("ok");
        });
        SecurityCheckService service = new SecurityCheckService(
                List.of(() -> List.of(one), () -> List.of(two)), new MockEnvironment(), new SecurityProperties());

        SecurityCheckReport report = service.run();

        assertThat(report.summary().total()).isEqualTo(2);
        // 检查项会查库,需要请求线程上的租户上下文,所以不能放进线程池
        assertThat(threads).containsOnly(Thread.currentThread().getName());
    }

    @Test
    void duplicateIdsAreRejectedAtStartup() {
        assertThatThrownBy(() -> new SecurityCheckService(
                List.of(() -> List.of(check("dup", Severity.LOW, CheckResult.pass("a"))),
                        () -> List.of(check("dup", Severity.LOW, CheckResult.pass("b")))),
                new MockEnvironment(), new SecurityProperties()))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("dup");
    }

    @Test
    void theReportKnowsWhetherItDescribesAProductionRun() {
        assertThat(service().run().production()).isTrue();
        MockEnvironment dev = new MockEnvironment();
        dev.setActiveProfiles("dev");
        assertThat(new SecurityCheckService(List.of(), dev, new SecurityProperties()).run().production()).isFalse();
    }
}
