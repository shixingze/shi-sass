package com.shi.saas.module.system.dto.tenant;

import com.shi.saas.framework.dataclass.DataClass;
import com.shi.saas.framework.dataclass.Level;
import com.shi.saas.framework.dataclass.MaskType;

import java.time.LocalDateTime;

/** platform:平台租户(不可停用、删除、换套餐)。联系人信息按数据分级脱敏。 */
public record TenantResp(
        Long id,
        String code,
        String name,
        Long packageId,
        String packageName,
        @DataClass(value = Level.CONFIDENTIAL, label = "联系人") String contactName,
        @DataClass(value = Level.RESTRICTED, mask = MaskType.MOBILE, label = "联系电话") String contactPhone,
        String domain,
        Integer maxUsers,
        LocalDateTime expireAt,
        Integer status,
        String remark,
        boolean platform,
        LocalDateTime createdAt) {
}
