package com.shi.saas.framework.tenant;

import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.ShiException;

import java.util.Optional;
import java.util.function.Supplier;

/**
 * 当前线程的租户上下文。
 * <p>租户只能来自已认证的 Principal(或受控的 {@link #runAs}),不接受请求参数。
 * 访问租户表而上下文为空时 {@link #require()} 直接抛异常(fail closed)。
 */
public final class TenantContext {

    private static final ThreadLocal<Long> HOLDER = new ThreadLocal<>();

    private TenantContext() {
    }

    public static Optional<Long> current() {
        return Optional.ofNullable(HOLDER.get());
    }

    public static long require() {
        Long id = HOLDER.get();
        if (id == null) {
            throw new ShiException(CommonErrorCode.TENANT_MISSING);
        }
        return id;
    }

    public static void set(long tenantId) {
        HOLDER.set(tenantId);
    }

    public static void clear() {
        HOLDER.remove();
    }

    /** 在指定租户下执行,结束后恢复原上下文。定时任务、异步任务必须显式使用。 */
    public static <T> T runAs(long tenantId, Supplier<T> action) {
        Long previous = HOLDER.get();
        HOLDER.set(tenantId);
        try {
            return action.get();
        } finally {
            if (previous == null) {
                HOLDER.remove();
            } else {
                HOLDER.set(previous);
            }
        }
    }

    public static void runAs(long tenantId, Runnable action) {
        runAs(tenantId, () -> {
            action.run();
            return null;
        });
    }
}
