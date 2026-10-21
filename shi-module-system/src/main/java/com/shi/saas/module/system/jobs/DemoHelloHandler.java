package com.shi.saas.module.system.jobs;

import com.shi.saas.framework.job.JobContext;
import com.shi.saas.framework.job.JobHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class DemoHelloHandler implements JobHandler {
    private static final Logger log = LoggerFactory.getLogger(DemoHelloHandler.class);

    public String name() { return "demo.hello"; }
    public String description() { return "演示:打印一行日志"; }

    public void execute(JobContext ctx) {
        log.info("hello from job {}, params={}, manual={}", ctx.jobId(), ctx.params(), ctx.manual());
    }
}