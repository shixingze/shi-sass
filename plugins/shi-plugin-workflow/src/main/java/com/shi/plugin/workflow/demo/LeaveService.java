package com.shi.plugin.workflow.demo;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.shi.plugin.workflow.api.StartCommand;
import com.shi.plugin.workflow.api.WorkflowFacade;
import com.shi.plugin.workflow.convert.WorkflowConvert;
import com.shi.plugin.workflow.dto.DefinitionCreateReq;
import com.shi.plugin.workflow.dto.LeaveCreateReq;
import com.shi.plugin.workflow.dto.LeaveQuery;
import com.shi.plugin.workflow.dto.LeaveResp;
import com.shi.plugin.workflow.entity.WfDefinition;
import com.shi.plugin.workflow.entity.WfDemoLeave;
import com.shi.plugin.workflow.mapper.WfDefinitionMapper;
import com.shi.plugin.workflow.mapper.WfDemoLeaveMapper;
import com.shi.plugin.workflow.service.DefinitionService;
import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.PageResult;
import com.shi.saas.common.api.ShiException;
import com.shi.saas.common.util.Like;
import com.shi.saas.framework.audit.AuditContext;
import com.shi.saas.framework.audit.AuditDiff;
import com.shi.saas.framework.security.CurrentUser;
import com.shi.saas.framework.security.ShiPrincipal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 请假单业务 —— 演示"业务模块自己管流程"。
 *
 * <p>三件事就是国内业务绑定的全部要点:
 * <ol>
 *   <li><b>创建单据即发起流程</b>:同一个事务,单据在、流程就在;</li>
 *   <li><b>业务表不存流程字段</b>:绑定在 {@code plugin_wf_binding},这里只从门面查 instanceId 用于展示;</li>
 *   <li><b>业务状态由业务自己改</b>:流程回调到 {@link LeaveBizHandler},而不是引擎替业务改表。</li>
 * </ol>
 */
@Service
public class LeaveService {

    private final WfDemoLeaveMapper leaveMapper;
    private final WfDefinitionMapper definitionMapper;
    private final DefinitionService definitionService;
    private final WorkflowFacade facade;
    private final WorkflowConvert convert;

    public LeaveService(WfDemoLeaveMapper leaveMapper, WfDefinitionMapper definitionMapper,
                        DefinitionService definitionService, WorkflowFacade facade,
                        WorkflowConvert convert) {
        this.leaveMapper = leaveMapper;
        this.definitionMapper = definitionMapper;
        this.definitionService = definitionService;
        this.facade = facade;
        this.convert = convert;
    }

    public PageResult<LeaveResp> page(LeaveQuery query) {
        String keyword = Like.escape(query.keyword());
        LambdaQueryWrapper<WfDemoLeave> wrapper = new LambdaQueryWrapper<WfDemoLeave>()
                .and(keyword != null, w -> w.like(WfDemoLeave::getTitle, keyword)
                        .or().like(WfDemoLeave::getReason, keyword))
                .eq(query.status() != null, WfDemoLeave::getStatus, query.status())
                .orderByDesc(WfDemoLeave::getCreatedAt);
        int current = query.page() == null || query.page() < 1 ? 1 : query.page();
        int size = query.size() == null || query.size() < 1 ? 10 : Math.min(query.size(), 100);
        Page<WfDemoLeave> page = leaveMapper.selectPage(Page.of(current, size), wrapper);
        List<LeaveResp> rows = page.getRecords().stream().map(this::toResp).toList();
        return new PageResult<>(rows, page.getTotal(), page.getCurrent(), page.getSize());
    }

    @Transactional
    public LeaveResp create(LeaveCreateReq req) {
        ensureLeaveFlow();

        ShiPrincipal principal = CurrentUser.principal().orElse(null);
        WfDemoLeave leave = new WfDemoLeave();
        leave.setTitle(req.title().trim());
        leave.setDays(req.days() == null ? 1 : req.days());
        leave.setReason(req.reason());
        leave.setStatus(1);
        leave.setApplicantId(principal == null ? null : principal.userId());
        leave.setApplicantName(principal == null ? "系统"
                : (principal.nickname() == null || principal.nickname().isBlank()
                ? principal.username() : principal.nickname()));
        leaveMapper.insert(leave);
        AuditContext.bizId(leave.getId());
        AuditContext.changes(AuditDiff.of(null, leave));

        Map<String, Object> variables = Map.of(
                "title", leave.getTitle(),
                "days", leave.getDays());
        facade.start(new StartCommand(DefaultFlows.LEAVE_KEY,
                "LEAVE-" + leave.getId(), "leave", leave.getId().toString(), variables));
        return toResp(leave);
    }

    @Transactional
    public void withdraw(Long leaveId, String reason) {
        WfDemoLeave leave = leaveMapper.selectById(leaveId);
        if (leave == null) {
            throw new ShiException(CommonErrorCode.NOT_FOUND, "请假单不存在");
        }
        Long instanceId = facade.findInstanceId("leave", leaveId.toString())
                .orElseThrow(() -> new ShiException(CommonErrorCode.BAD_REQUEST, "这张请假单没有关联流程"));
        facade.withdraw(instanceId, reason);
        leaveMapper.updateById(leave);
    }

    public Optional<Long> instanceIdOf(Long leaveId) {
        return facade.findInstanceId("leave", leaveId.toString());
    }

    private LeaveResp toResp(WfDemoLeave leave) {
        Optional<Long> instanceId = facade.findInstanceId("leave", leave.getId().toString());
        String instanceStatus = instanceId.map(facade::instanceStatus).orElse(null);
        return convert.toResp(leave, instanceId.orElse(null), instanceStatus);
    }

    /**
     * 首次使用时自动建好"请假审批"流程并发布,保证演示开箱可用。
     * 并发下可能重复创建,由唯一索引兜住,忽略即可。
     */
    private void ensureLeaveFlow() {
        WfDefinition definition = definitionMapper.selectOne(new LambdaQueryWrapper<WfDefinition>()
                .eq(WfDefinition::getDefKey, DefaultFlows.LEAVE_KEY));
        if (definition != null && definition.getPublishedVersion() != null) {
            return;
        }
        try {
            if (definition == null) {
                definitionService.create(new DefinitionCreateReq(DefaultFlows.LEAVE_KEY, "请假审批",
                        "人事", "内置演示流程:主管审批 + 天数分支 + 人事备案",
                        DefaultFlows.LEAVE_APPROVAL));
                definition = definitionMapper.selectOne(new LambdaQueryWrapper<WfDefinition>()
                        .eq(WfDefinition::getDefKey, DefaultFlows.LEAVE_KEY));
            }
            if (definition != null && definition.getPublishedVersion() == null) {
                definitionService.publish(definition.getId());
            }
        } catch (ShiException | org.springframework.dao.DuplicateKeyException ignored) {
            // 另一个请求刚好也在初始化:让它继续,后面按"已发布"走
            if (definition == null) {
                definition = definitionMapper.selectOne(new LambdaQueryWrapper<WfDefinition>()
                        .eq(WfDefinition::getDefKey, DefaultFlows.LEAVE_KEY));
            }
            if (definition != null && definition.getPublishedVersion() == null) {
                definitionService.publish(definition.getId());
            }
        }
    }
}
