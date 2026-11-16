package com.shi.saas.module.system.dto.file;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/** 文件列表查询。keyword 匹配文件名;bizType / bizId 用于按业务对象归集附件。 */
public record FileQuery(
        @Size(max = 100) String keyword,
        @Size(max = 64) String bizType,
        @Size(max = 64) String bizId,
        @Min(1) Integer page,
        @Min(1) @Max(200) Integer size) {

    public FileQuery {
        page = page == null ? 1 : page;
        size = size == null ? 20 : size;
    }
}
