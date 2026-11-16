package com.shi.saas.module.system.dto.user;

import com.shi.saas.framework.dataclass.DataClass;
import com.shi.saas.framework.dataclass.Level;
import com.shi.saas.framework.dataclass.MaskType;

/** generatedPassword 仅在系统生成了随机密码时有值;管理员自己指定密码时为 null。 */
public record ResetPasswordResp(
        // 一次性口令:这个接口的目的就是把它交给管理员,所以显式声明响应里不脱敏;审计与日志仍按 RESTRICTED 处理
        @DataClass(value = Level.RESTRICTED, mask = MaskType.NONE, label = "一次性密码") String generatedPassword) {
}
