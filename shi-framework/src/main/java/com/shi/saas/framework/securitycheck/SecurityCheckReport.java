package com.shi.saas.framework.securitycheck;

import java.time.Instant;
import java.util.List;

/** 体检报告。items 的顺序:失败 → 警告 → 通过;同状态内按严重程度降序、再按 id。 */
public record SecurityCheckReport(Instant ranAt, long durationMs, boolean production, Summary summary, List<Item> items) {

    public record Summary(int total, int passed, int warned, int failed) {
    }

    public record Item(String id, String title, Severity severity, Status status, String message, String advice) {
    }
}
