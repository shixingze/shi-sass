package com.shi.saas.module.system.dto.tenant;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

/**
 * 修改租户:整体提交(编码不可改)。expireAt 为空表示永久有效,所以这里不能用"null=不修改"的约定;
 * 联系人、联系电话原样提交脱敏回显值表示不修改。
 */
public record TenantUpdateReq(
        @NotBlank @Size(max = 64) String name,
        @NotNull Long packageId,
        @Size(max = 64) String contactName,
        @Size(max = 32) String contactPhone,
        @Size(max = 128) @Pattern(regexp = "^[A-Za-z0-9]([A-Za-z0-9.-]*[A-Za-z0-9])?$", message = "域名格式不正确") String domain,
        @NotNull @Min(-1) Integer maxUsers,
        LocalDateTime expireAt,
        @NotNull @Min(0) @Max(1) Integer status,
        @Size(max = 255) String remark) {
}
