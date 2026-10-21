package com.shi.saas.framework.job;

/**
 * 一次任务执行的上下文。
 *
 * @param jobId   任务 ID
 * @param params  任务参数(管理员在界面填写的原始文本,可能为空)
 * @param manual  是否由管理员手动触发
 */
public record JobContext(long jobId, String params, boolean manual) {
}
