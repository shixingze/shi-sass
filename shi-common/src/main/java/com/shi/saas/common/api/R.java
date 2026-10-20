package com.shi.saas.common.api;

import lombok.Getter;
import lombok.Setter;

/** 统一响应:{ code, message, data, traceId }。 */
@Getter
public class R<T> {

    private final int code;
    private final String message;
    private final T data;

    @Setter
    private String traceId;

    private R(int code, String message, T data) {
        this.code = code;
        this.message = message;
        this.data = data;
    }

    public static <T> R<T> ok(T data) {
        return new R<>(CommonErrorCode.SUCCESS.code(), CommonErrorCode.SUCCESS.message(), data);
    }

    public static R<Void> ok() {
        return ok(null);
    }

    public static <T> R<T> fail(ErrorCode errorCode, String message) {
        return new R<>(errorCode.code(), message, null);
    }

    public static <T> R<T> fail(ErrorCode errorCode) {
        return fail(errorCode, errorCode.message());
    }
}
