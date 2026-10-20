package com.shi.saas.common.api;

/**
 * 错误码契约。各模块用枚举实现,码段约定:
 * 0 成功;1xxx 通用;2xxx 认证;3xxx 租户;4xxx 及以上业务模块自行分配。
 */
public interface ErrorCode {

    int code();

    String message();
}
