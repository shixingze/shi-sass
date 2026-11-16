package com.shi.saas.module.system.dto.dict;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/** 修改字典类型。类型编码不可修改(字典数据和业务代码都按编码引用)。 */
public record DictTypeUpdateReq(
        @Size(min = 1, max = 100) String name,
        @Min(0) @Max(1) Integer status,
        @Size(max = 255) String remark) {
}
