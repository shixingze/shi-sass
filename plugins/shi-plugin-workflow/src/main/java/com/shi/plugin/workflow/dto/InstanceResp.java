package com.shi.plugin.workflow.dto;

import java.time.LocalDateTime;

/** 流程实例列表项。 */
public record InstanceResp(Long id,
                           String defKey,
                           String defName,
                           Integer defVersion,
                           String businessKey,
                           String bizType,
                           String bizId,
                           String status,
                           String starterName,
                           LocalDateTime startedAt,
                           LocalDateTime endedAt,
                           String currentNodes) {
}
