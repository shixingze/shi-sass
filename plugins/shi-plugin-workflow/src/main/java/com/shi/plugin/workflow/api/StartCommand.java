package com.shi.plugin.workflow.api;

import java.util.Map;

/**
 * 业务模块发起流程的入参。
 *
 * @param defKey      已发布流程的 key
 * @param businessKey 业务单号(可空)
 * @param bizType     业务类型,例如 leave / inspection_order
 * @param bizId       业务主键
 * @param variables   流程变量(会进入引擎变量表,可用于网关条件)
 */
public record StartCommand(String defKey,
                           String businessKey,
                           String bizType,
                           String bizId,
                           Map<String, Object> variables) {
}
