package com.shi.saas.module.system.dto.dict;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/** 修改字典数据。所属类型和字典值不可修改(业务数据里存的是值,改了会让已有数据失去含义)。 */
public record DictDataUpdateReq(
        @Size(min = 1, max = 100) String label,
        Integer sort,
        @Size(max = 32) String color,
        @Min(0) @Max(1) Integer status,
        @Size(max = 255) String remark) {
}
