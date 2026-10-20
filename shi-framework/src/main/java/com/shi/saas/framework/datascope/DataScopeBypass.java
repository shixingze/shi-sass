package com.shi.saas.framework.datascope;

import java.util.function.Supplier;

/**
 * 显式绕过数据权限(系统任务、数据迁移、报表汇总等没有登录主体的内部场景)。
 * 绕过只对当前线程、当前调用范围有效,且不绕过租户隔离。代码评审时应重点检查这个类的使用处。
 */
public final class DataScopeBypass {

    private static final ThreadLocal<Boolean> ACTIVE = new ThreadLocal<>();

    private DataScopeBypass() {
    }

    public static boolean active() {
        return Boolean.TRUE.equals(ACTIVE.get());
    }

    public static <T> T run(Supplier<T> action) {
        Boolean previous = ACTIVE.get();
        ACTIVE.set(Boolean.TRUE);
        try {
            return action.get();
        } finally {
            if (previous == null) {
                ACTIVE.remove();
            } else {
                ACTIVE.set(previous);
            }
        }
    }
}
