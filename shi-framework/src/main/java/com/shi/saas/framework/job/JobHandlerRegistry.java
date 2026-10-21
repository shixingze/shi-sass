package com.shi.saas.framework.job;

import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 所有 {@link JobHandler} Bean 的名册。名称重复在启动时直接失败,避免两个处理器互相覆盖。 */
public class JobHandlerRegistry {

    private final Map<String, JobHandler> handlers = new LinkedHashMap<>();

    public JobHandlerRegistry(Collection<JobHandler> beans) {
        for (JobHandler handler : beans) {
            String name = handler.name();
            if (name == null || name.isBlank()) {
                throw new IllegalStateException("定时任务处理器名称不能为空:" + handler.getClass().getName());
            }
            JobHandler previous = handlers.put(name, handler);
            if (previous != null) {
                throw new IllegalStateException("定时任务处理器名称重复:" + name + "("
                        + previous.getClass().getName() + " 与 " + handler.getClass().getName() + ")");
            }
        }
    }

    public Optional<JobHandler> find(String name) {
        return Optional.ofNullable(name == null ? null : handlers.get(name));
    }

    /** 按名称排序,给界面的下拉框用。 */
    public List<JobHandler> all() {
        return handlers.values().stream().sorted(Comparator.comparing(JobHandler::name)).toList();
    }
}
