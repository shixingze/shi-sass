package com.shi.saas.module.system.dto.file;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 修改文件信息。只能改展示名与备注:扩展名不允许改(内容类型由内容决定,改名会让类型与内容脱节)。
 * remark 传空串表示清空,传 null 表示不修改。
 */
public record FileUpdateReq(
        @NotBlank @Size(max = 255) String name,
        @Size(max = 255) String remark) {
}
