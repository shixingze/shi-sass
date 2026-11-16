package com.shi.saas.module.system.dto.dict;

public record DictDataResp(
        Long id,
        String dictType,
        String label,
        String value,
        Integer sort,
        String color,
        Integer status,
        String remark) {
}
