package com.shi.plugin.workflow.dto;

import java.util.Map;

/** 发起流程。业务模块也可以直接调 WorkflowFacade.start。 */
public record StartInstanceReq(String defKey,
                               String bizType,
                               String bizId,
                               String businessKey,
                               Map<String, Object> variables) {
}
