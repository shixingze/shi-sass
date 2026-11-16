package com.shi.saas.module.system.dto.tenant;

import com.shi.saas.framework.dataclass.DataClass;
import com.shi.saas.framework.dataclass.Level;
import com.shi.saas.framework.dataclass.MaskType;

/** initialPassword 仅在系统生成了随机密码时有值,而且只返回这一次。 */
public record TenantCreateResp(
        TenantResp tenant,
        String adminUsername,
        // 一次性口令:这个接口的目的就是把它交给平台管理员,所以显式声明响应里不脱敏;审计与日志仍按 RESTRICTED 处理
        @DataClass(value = Level.RESTRICTED, mask = MaskType.NONE, label = "初始密码") String initialPassword) {
}
