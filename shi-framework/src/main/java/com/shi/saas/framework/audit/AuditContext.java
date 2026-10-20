package com.shi.saas.framework.audit;

import java.util.ArrayList;
import java.util.List;

/**
 * 当前审计作用域(由 {@link AuditInterceptor} 在 {@link AuditLog} 方法执行期间开启)。
 * 业务代码在这里补充字段变更与业务对象 ID;没有开启作用域时(例如被别的入口调用)所有方法都是空操作,
 * 所以服务层可以无条件调用。
 */
public final class AuditContext {

    private static final ThreadLocal<Scope> HOLDER = new ThreadLocal<>();

    private AuditContext() {
    }

    /** 追加字段变更。 */
    public static void changes(List<FieldChange> changes) {
        Scope scope = HOLDER.get();
        if (scope != null && changes != null) {
            scope.changes.addAll(changes);
        }
    }

    /** 指定业务对象 ID(优先于注解里的 bizId 表达式);新建时 ID 在方法内才产生,用这个。 */
    public static void bizId(Object id) {
        Scope scope = HOLDER.get();
        if (scope != null && id != null) {
            scope.bizId = String.valueOf(id);
        }
    }

    static Scope open() {
        Scope scope = new Scope(HOLDER.get());
        HOLDER.set(scope);
        return scope;
    }

    static final class Scope implements AutoCloseable {
        private final Scope previous;
        private final List<FieldChange> changes = new ArrayList<>();
        private String bizId;

        private Scope(Scope previous) {
            this.previous = previous;
        }

        List<FieldChange> changes() {
            return changes;
        }

        String bizId() {
            return bizId;
        }

        @Override
        public void close() {
            if (previous == null) {
                HOLDER.remove();
            } else {
                HOLDER.set(previous);
            }
        }
    }
}
