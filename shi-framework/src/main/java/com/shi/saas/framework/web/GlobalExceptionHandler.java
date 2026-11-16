package com.shi.saas.framework.web;

import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.ErrorCode;
import com.shi.saas.common.api.R;
import com.shi.saas.common.api.ShiException;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.util.stream.Collectors;

/** 统一异常处理:不向客户端泄漏堆栈和内部细节,统一带 traceId。 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(ShiException.class)
    public ResponseEntity<R<Void>> handleShi(ShiException e) {
        ErrorCode code = e.getErrorCode();
        return build(statusOf(code), R.fail(code, e.getMessage()));
    }

    @ExceptionHandler(BindException.class)
    public ResponseEntity<R<Void>> handleBind(BindException e) {
        String detail = e.getBindingResult().getFieldErrors().stream()
                .map((FieldError fe) -> fe.getField() + ": " + fe.getDefaultMessage())
                .collect(Collectors.joining("; "));
        return build(HttpStatus.BAD_REQUEST, R.fail(CommonErrorCode.BAD_REQUEST, detail));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<R<Void>> handleConstraint(ConstraintViolationException e) {
        String detail = e.getConstraintViolations().stream()
                .map(v -> v.getPropertyPath() + ": " + v.getMessage())
                .collect(Collectors.joining("; "));
        return build(HttpStatus.BAD_REQUEST, R.fail(CommonErrorCode.BAD_REQUEST, detail));
    }

    /** 缺少必填查询参数、参数类型不对(例如 id 传了非数字):客户端错误,不是 500。 */
    @ExceptionHandler({MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<R<Void>> handleBadParameter(Exception e) {
        return build(HttpStatus.BAD_REQUEST, R.fail(CommonErrorCode.BAD_REQUEST, "请求参数缺失或格式不正确"));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<R<Void>> handleUnreadable(HttpMessageNotReadableException e) {
        return build(HttpStatus.BAD_REQUEST, R.fail(CommonErrorCode.BAD_REQUEST, "请求体格式不正确"));
    }

    /**
     * 容器的 multipart 上限(spring.servlet.multipart.max-file-size)在进入 Controller 之前就生效,
     * 这里转成统一错误码,避免前端拿到容器默认的 HTML 错误页。
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<R<Void>> handleUploadTooLarge(MaxUploadSizeExceededException e) {
        return build(HttpStatus.PAYLOAD_TOO_LARGE, R.fail(CommonErrorCode.PAYLOAD_TOO_LARGE));
    }

    /** 方法级鉴权(@PreAuthorize)在 Controller 内抛出,不会经过 Security 过滤器链的处理器,这里统一转换为 403。 */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<R<Void>> handleDenied(AccessDeniedException e) {
        return build(HttpStatus.FORBIDDEN, R.fail(CommonErrorCode.FORBIDDEN));
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<R<Void>> handleAuthentication(AuthenticationException e) {
        return build(HttpStatus.UNAUTHORIZED, R.fail(CommonErrorCode.UNAUTHORIZED));
    }

    @ExceptionHandler(DuplicateKeyException.class)
    public ResponseEntity<R<Void>> handleDuplicate(DuplicateKeyException e) {
        log.warn("唯一约束冲突: {}", e.getMostSpecificCause().getMessage());
        return build(HttpStatus.CONFLICT, R.fail(CommonErrorCode.CONFLICT, "数据已存在"));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<R<Void>> handleOther(Exception e) {
        // 业务异常可能在 MyBatis 拦截器、事务代理等内部被包装,沿异常链找回来
        ShiException wrapped = findShiException(e);
        if (wrapped != null) {
            return handleShi(wrapped);
        }
        log.error("未处理的异常", e);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, R.fail(CommonErrorCode.INTERNAL_ERROR));
    }

    private static ShiException findShiException(Throwable throwable) {
        Throwable current = throwable;
        for (int depth = 0; current != null && depth < 10; depth++) {
            if (current instanceof ShiException shi) {
                return shi;
            }
            current = current.getCause() == current ? null : current.getCause();
        }
        return null;
    }

    private static HttpStatus statusOf(ErrorCode code) {
        int c = code.code();
        if (c == CommonErrorCode.NOT_FOUND.code()) {
            return HttpStatus.NOT_FOUND;
        }
        if (c == CommonErrorCode.CONFLICT.code()) {
            return HttpStatus.CONFLICT;
        }
        if (c == CommonErrorCode.UNAUTHORIZED.code()
                || c == CommonErrorCode.LOGIN_FAILED.code()
                || c == CommonErrorCode.TENANT_MISSING.code()) {
            return HttpStatus.UNAUTHORIZED;
        }
        if (c == CommonErrorCode.TOO_MANY_REQUESTS.code()) {
            return HttpStatus.TOO_MANY_REQUESTS;
        }
        if (c == CommonErrorCode.FORBIDDEN.code()
                || c == CommonErrorCode.TENANT_DISABLED.code()
                || c == CommonErrorCode.PASSWORD_CHANGE_REQUIRED.code()
                || c == CommonErrorCode.CSRF_INVALID.code()) {
            return HttpStatus.FORBIDDEN;
        }
        if (c == CommonErrorCode.WEAK_PASSWORD.code()) {
            return HttpStatus.BAD_REQUEST;
        }
        if (c == CommonErrorCode.PAYLOAD_TOO_LARGE.code()) {
            return HttpStatus.PAYLOAD_TOO_LARGE;
        }
        if (c == CommonErrorCode.UNSUPPORTED_MEDIA_TYPE.code()) {
            return HttpStatus.UNSUPPORTED_MEDIA_TYPE;
        }
        if (c >= 1000 && c < 1999) {
            return HttpStatus.BAD_REQUEST;
        }
        return HttpStatus.UNPROCESSABLE_ENTITY;
    }

    private static ResponseEntity<R<Void>> build(HttpStatus status, R<Void> body) {
        body.setTraceId(MDC.get(TraceIdFilter.MDC_KEY));
        return ResponseEntity.status(status).body(body);
    }
}
