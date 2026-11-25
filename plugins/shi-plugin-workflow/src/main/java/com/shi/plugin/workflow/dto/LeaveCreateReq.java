package com.shi.plugin.workflow.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 新建请假单(演示业务)。 */
public record LeaveCreateReq(
        @NotBlank @Size(max = 128) String title,
        @Min(1) @Max(365) Integer days,
        @Size(max = 255) String reason) {
}
