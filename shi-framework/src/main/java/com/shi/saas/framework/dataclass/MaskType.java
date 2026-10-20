package com.shi.saas.framework.dataclass;

/**
 * 脱敏方式。{@link #DEFAULT} 按级别取默认:CONFIDENTIAL → PARTIAL,RESTRICTED → FULL。
 * {@link #NONE} 表示"明确声明响应里不脱敏"(例如只返回一次的一次性口令),级别仍然影响审计与日志。
 */
public enum MaskType {

    DEFAULT,
    NONE,
    /** 保留首尾各至多 2 个字符,中间用 * 代替:John → Jo*n。 */
    PARTIAL,
    /** 全部替换为 ******。 */
    FULL,
    /** 手机号:138****5678。 */
    MOBILE,
    /** 邮箱:j***@example.com。 */
    EMAIL,
    /** 身份证:110**********1234。 */
    ID_CARD,
    /** 银行卡:622202******1234。 */
    BANK_CARD
}
