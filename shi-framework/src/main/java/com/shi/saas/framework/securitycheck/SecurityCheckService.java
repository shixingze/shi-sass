package com.shi.saas.framework.securitycheck;

import com.shi.saas.framework.security.SecurityProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.Environment;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 体检执行器:收集所有 {@link SecurityCheckContributor} 的检查项,<b>在调用线程里按顺序执行</b>
 * (检查项可能要查库,需要请求线程上的租户上下文,所以不放进线程池)。
 * 单项抛异常记为失败,报告里只写异常类型,详情进日志。
 */
@Slf4j
public class SecurityCheckService {

    private final List<SecurityCheck> checks;
    private final Environment environment;
    private final SecurityProperties security;

    public SecurityCheckService(List<SecurityCheckContributor> contributors, Environment environment,
                                SecurityProperties security) {
        List<SecurityCheck> all = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (SecurityCheckContributor contributor : contributors) {
            for (SecurityCheck check : contributor.checks()) {
                if (!ids.add(check.id())) {
                    throw new IllegalStateException("体检项 id 重复:" + check.id());
                }
                all.add(check);
            }
        }
        this.checks = List.copyOf(all);
        this.environment = environment;
        this.security = security;
    }

    public SecurityCheckReport run() {
        Instant started = Instant.now();
        CheckContext context = new CheckContext(environment, security);
        List<SecurityCheckReport.Item> items = new ArrayList<>();
        for (SecurityCheck check : checks) {
            items.add(execute(check, context));
        }
        items.sort(Comparator
                .comparing((SecurityCheckReport.Item i) -> i.status()).reversed()
                .thenComparing(Comparator.comparing((SecurityCheckReport.Item i) -> i.severity()).reversed())
                .thenComparing(SecurityCheckReport.Item::id));

        int passed = 0;
        int warned = 0;
        int failed = 0;
        for (SecurityCheckReport.Item item : items) {
            switch (item.status()) {
                case PASS -> passed++;
                case WARN -> warned++;
                case FAIL -> failed++;
            }
        }
        return new SecurityCheckReport(started, Duration.between(started, Instant.now()).toMillis(),
                context.production(), new SecurityCheckReport.Summary(items.size(), passed, warned, failed), items);
    }

    private SecurityCheckReport.Item execute(SecurityCheck check, CheckContext context) {
        CheckResult result;
        try {
            result = check.run(context);
            if (result == null) {
                throw new IllegalStateException("检查项没有返回结果");
            }
        } catch (RuntimeException e) {
            log.warn("体检项 [{}] 执行失败", check.id(), e);
            result = CheckResult.fail("检查未能执行(" + e.getClass().getSimpleName() + ")", "查看服务端日志中 trace 对应的异常");
        }
        return new SecurityCheckReport.Item(check.id(), check.title(), check.severity(), result.status(),
                result.message(), result.advice());
    }
}
