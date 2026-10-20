package com.shi.saas.common.api;

/** 业务异常。携带错误码,由全局异常处理器转换为统一响应。 */
public class ShiException extends RuntimeException {

    private final transient ErrorCode errorCode;

    public ShiException(ErrorCode errorCode) {
        super(errorCode.message());
        this.errorCode = errorCode;
    }

    public ShiException(ErrorCode errorCode, String detail) {
        super(detail);
        this.errorCode = errorCode;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }
}
