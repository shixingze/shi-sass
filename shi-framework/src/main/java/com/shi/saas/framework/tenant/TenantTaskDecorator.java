package com.shi.saas.framework.tenant;

import org.springframework.core.task.TaskDecorator;

/** 把提交任务时的租户上下文带到异步线程,执行完清理。 */
public class TenantTaskDecorator implements TaskDecorator {

    @Override
    public Runnable decorate(Runnable runnable) {
        Long tenantId = TenantContext.current().orElse(null);
        return () -> {
            try {
                if (tenantId != null) {
                    TenantContext.set(tenantId);
                }
                runnable.run();
            } finally {
                TenantContext.clear();
            }
        };
    }
}
