package com.shi.saas.module.system.dto.user;

import com.shi.saas.framework.dataclass.DataClass;
import com.shi.saas.framework.dataclass.Level;
import com.shi.saas.framework.dataclass.MaskType;

/**
 * 用户的联系方式明文。只有「查看敏感信息」接口(需要 data:unmask,并写审计)会返回明文;
 * 其余接口里同样的字段始终是脱敏值。
 */
public record UserSensitiveResp(
        Long id,
        @DataClass(value = Level.CONFIDENTIAL, mask = MaskType.EMAIL, label = "邮箱") String email,
        @DataClass(value = Level.RESTRICTED, mask = MaskType.MOBILE, label = "手机号") String mobile) {
}
