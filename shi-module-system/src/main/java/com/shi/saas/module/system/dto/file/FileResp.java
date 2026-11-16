package com.shi.saas.module.system.dto.file;

import java.time.LocalDateTime;

/**
 * 文件元数据。sizeBytes 是字节数:后端 Long 一律序列化为字符串,前端按字符串解析后再格式化。
 */
public record FileResp(
        Long id,
        String name,
        String extension,
        String contentType,
        long sizeBytes,
        String sha256,
        String storageType,
        String bizType,
        String bizId,
        String remark,
        LocalDateTime createdAt) {
}
