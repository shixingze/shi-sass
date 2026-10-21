package com.shi.saas.server;

import com.shi.saas.framework.job.JobContext;
import com.shi.saas.framework.job.JobHandler;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 测试用的任务处理器:记录每次执行收到的上下文;参数为 {@code fail} 时抛异常;参数为 {@code bad} 时保存阶段就被拒绝。
 * 放在测试源码里,经组件扫描注册——证明"实现 JobHandler 并声明为 Bean"就是全部的接入方式。
 */
@Component
class TestRecordingJobHandler implements JobHandler {

    static final String NAME = "test.record";

    private final List<JobContext> calls = new CopyOnWriteArrayList<>();

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public String description() {
        return "测试处理器";
    }

    @Override
    public void validateParams(String params) {
        if ("bad".equals(params)) {
            throw new IllegalArgumentException("参数不能是 bad");
        }
    }

    @Override
    public void execute(JobContext context) {
        calls.add(context);
        if ("fail".equals(context.params())) {
            throw new IllegalStateException("故意失败");
        }
    }

    List<JobContext> calls() {
        return calls;
    }

    long countFor(long jobId) {
        return calls.stream().filter(c -> c.jobId() == jobId).count();
    }
}
