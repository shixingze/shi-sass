package com.shi.saas.framework.securitycheck;

/**
 * 单项结果。message 说明现状,advice 说明怎么改。两者都会展示给管理员,
 * <b>不得包含密钥、口令等秘密值</b>(报告可能被截图或转发)。
 */
public record CheckResult(Status status, String message, String advice) {

    public static CheckResult pass(String message) {
        return new CheckResult(Status.PASS, message, null);
    }

    public static CheckResult warn(String message, String advice) {
        return new CheckResult(Status.WARN, message, advice);
    }

    public static CheckResult fail(String message, String advice) {
        return new CheckResult(Status.FAIL, message, advice);
    }
}
