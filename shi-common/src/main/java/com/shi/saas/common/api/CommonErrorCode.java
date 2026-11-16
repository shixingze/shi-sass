package com.shi.saas.common.api;

public enum CommonErrorCode implements ErrorCode {

    SUCCESS(0, "ok"),

    BAD_REQUEST(1000, "请求参数不合法"),
    NOT_FOUND(1001, "资源不存在"),
    CONFLICT(1002, "资源冲突或已被他人修改"),
    /** 上传文件超过大小上限;HTTP 413。 */
    PAYLOAD_TOO_LARGE(1003, "文件大小超出限制"),
    /** 扩展名不在白名单内,或内容与扩展名不符;HTTP 415。 */
    UNSUPPORTED_MEDIA_TYPE(1004, "不支持的文件类型"),
    INTERNAL_ERROR(1999, "服务器内部错误"),

    UNAUTHORIZED(2000, "未登录或会话已失效"),
    FORBIDDEN(2001, "没有权限执行该操作"),
    /** 所有凭证类失败统一使用该提示,不区分租户/账号是否存在、是否停用或锁定,防止账号枚举。 */
    LOGIN_FAILED(2002, "租户、用户名或密码错误"),
    TOO_MANY_REQUESTS(2003, "尝试过于频繁,请稍后再试"),
    PASSWORD_CHANGE_REQUIRED(2005, "首次登录或密码已重置,请先修改密码"),
    CSRF_INVALID(2006, "请求缺少有效的 CSRF 令牌"),
    WEAK_PASSWORD(2007, "密码不符合安全策略"),

    TENANT_MISSING(3000, "缺少租户上下文"),
    TENANT_DISABLED(3001, "租户已停用或已过期");

    private final int code;
    private final String message;

    CommonErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }

    @Override
    public int code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }
}
