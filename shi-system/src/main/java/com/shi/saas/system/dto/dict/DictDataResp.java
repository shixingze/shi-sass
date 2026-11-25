package com.shi.saas.system.dto.dict;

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
