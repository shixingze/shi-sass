package com.shi.plugin.workflow.dto;

import java.time.LocalDateTime;

/** 流程定义列表项。 */
public record DefinitionResp(Long id,
                             String key,
                             String name,
                             String category,
                             Integer status,
                             Integer latestVersion,
                             Integer publishedVersion,
                             String remark,
                             LocalDateTime updatedAt) {
}
