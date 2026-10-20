package com.shi.saas.framework.dataclass;

/** 数据分级(架构文档第 9 节)。级别越高,在接口、审计、日志里的暴露越受限。 */
public enum Level {

    /** 名称、编码:任何出口都可明文。 */
    PUBLIC,
    /** 默认级别:备注、状态。 */
    INTERNAL,
    /** 邮箱、金额:审计只记脱敏值。 */
    CONFIDENTIAL,
    /** 手机号、证件号、密钥、密码:审计只记"已变更",不记原值与新值。 */
    RESTRICTED
}
