package com.shi.saas.framework.job;

import java.time.LocalDateTime;

/** 一次已开始的执行,由 {@link JobStore#start} 返回,结束时原样交回 {@link JobStore#finish}。 */
public record JobRun(long id, LocalDateTime startedAt) {
}
