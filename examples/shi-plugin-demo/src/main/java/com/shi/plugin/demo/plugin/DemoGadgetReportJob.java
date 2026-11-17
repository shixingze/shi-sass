package com.shi.plugin.demo.plugin;

import com.shi.saas.framework.job.JobContext;
import com.shi.saas.framework.job.JobHandler;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 插件提供的定时任务。声明为 Bean 即出现在「定时任务管理」的处理器下拉框里,主应用不需要注册。
 *
 * <p>注意:任务运行在调度线程里,<b>没有租户上下文</b>。要按租户干活必须自己
 * {@code TenantContext.runAs(tenantId, ...)},否则租户拦截器拿不到条件。
 */
@Slf4j
@Component
public class DemoGadgetReportJob implements JobHandler {

    @Override
    public String name() {
        return "plugin.demo.gadget-report";
    }

    @Override
    public String description() {
        return "示例插件:打印一条巡检日志(演示插件可自带任务处理器)";
    }

    @Override
    public void validateParams(String params) {
        if (params != null && params.length() > 200) {
            throw new IllegalArgumentException("参数最长 200 字符");
        }
    }

    @Override
    public void execute(JobContext context) {
        log.info("示例插件任务执行:jobId={} 参数={} 手动触发={}",
                context.jobId(), context.params(), context.manual());
    }
}
