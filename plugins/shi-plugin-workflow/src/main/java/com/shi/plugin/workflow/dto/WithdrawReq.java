package com.shi.plugin.workflow.dto;

import jakarta.validation.constraints.Size;

/** 撤回流程。 */
public record WithdrawReq(@Size(max = 500) String reason) {
}
