package com.shi.saas.framework.securitycheck;

import java.util.function.Function;

/** 一个体检项。 */
public interface SecurityCheck {

    /** 稳定的标识(kebab-case),用于脚本化与去重。 */
    String id();

    String title();

    /** 失败时的严重程度。 */
    Severity severity();

    /** 执行检查。抛出的异常会被记为失败,不影响其他检查项。 */
    CheckResult run(CheckContext context);

    /** 用 lambda 快速定义一个检查项。 */
    static SecurityCheck of(String id, String title, Severity severity, Function<CheckContext, CheckResult> body) {
        return new SecurityCheck() {
            @Override
            public String id() {
                return id;
            }

            @Override
            public String title() {
                return title;
            }

            @Override
            public Severity severity() {
                return severity;
            }

            @Override
            public CheckResult run(CheckContext context) {
                return body.apply(context);
            }
        };
    }
}
