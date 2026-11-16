package com.shi.saas.module.system.dto.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/**
 * 修改参数。键不可修改;null 表示不修改。
 * 敏感参数:提交占位符 ****** 表示保持原值;敏感标记只能打开,不能关闭(否则可以绕过脱敏读出明文)。
 */
public record ConfigUpdateReq(
        @Size(min = 1, max = 100) String name,
        @Size(max = 2048) String configValue,
        @Min(0) @Max(1) Integer sensitive,
        @Size(max = 255) String remark) {
}
