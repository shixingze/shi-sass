package com.shi.plugin.workflow.demo;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.shi.plugin.workflow.engine.BizActionContext;
import com.shi.plugin.workflow.engine.BizActionDispatcher;
import com.shi.plugin.workflow.entity.WfDemoLeave;
import com.shi.plugin.workflow.mapper.WfDemoLeaveMapper;
import com.shi.plugin.workflow.spi.BizActionHandler;
import org.springframework.stereotype.Component;

/**
 * 请假单的业务回调 —— 演示"业务自己能感知流程"。
 *
 * <p>注意它做的是<b>业务自己的事</b>:把请假单状态改成通过/驳回/撤回。
 * 引擎从不直接写 {@code plugin_wf_demo_leave},这就是"业务状态由业务维护"的边界。
 *
 * <p>流程节点上写的是 {@code "onEnter": "leaveBizHandler#handle"},所以既可以叫一个 Bean 名,
 * 也可以指向业务 Service 里的任意方法,不必为流程额外造一个接口。
 */
@Component("leaveBizHandler")
public class LeaveBizHandler implements BizActionHandler {

    private final WfDemoLeaveMapper leaveMapper;

    public LeaveBizHandler(WfDemoLeaveMapper leaveMapper) {
        this.leaveMapper = leaveMapper;
    }

    @Override
    public void handle(BizActionContext context) {
        if (context.bizId() == null) {
            return;
        }
        Long leaveId;
        try {
            leaveId = Long.parseLong(context.bizId());
        } catch (NumberFormatException e) {
            return;
        }
        int status;
        if ("onReject".equals(context.action())) {
            status = 3;
        } else if ("onWithdraw".equals(context.action())) {
            status = 4;
        } else if ("onEnter".equals(context.action()) && DefaultFlowsEnd.END_NODE.equals(context.nodeId())) {
            status = 2;
        } else {
            return;
        }
        leaveMapper.update(null, new LambdaUpdateWrapper<WfDemoLeave>()
                .eq(WfDemoLeave::getId, leaveId)
                .set(WfDemoLeave::getStatus, status));
    }

    /** 结束节点 id 常量,避免在字符串里写魔法值。 */
    static final class DefaultFlowsEnd {
        static final String END_NODE = "end";

        private DefaultFlowsEnd() {
        }
    }
}
