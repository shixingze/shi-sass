package com.shi.plugin.workflow.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.shi.plugin.workflow.contract.FlowDefinition;
import com.shi.plugin.workflow.contract.FlowParser;
import com.shi.plugin.workflow.convert.WorkflowConvert;
import com.shi.plugin.workflow.dto.InstanceDetailResp;
import com.shi.plugin.workflow.dto.InstanceQuery;
import com.shi.plugin.workflow.dto.InstanceResp;
import com.shi.plugin.workflow.dto.NodeStateResp;
import com.shi.plugin.workflow.dto.StartInstanceReq;
import com.shi.plugin.workflow.engine.WorkflowEngine;
import com.shi.plugin.workflow.engine.WorkflowStatus;
import com.shi.plugin.workflow.entity.WfInstance;
import com.shi.plugin.workflow.entity.WfOperation;
import com.shi.plugin.workflow.entity.WfToken;
import com.shi.plugin.workflow.entity.WfVersion;
import com.shi.plugin.workflow.mapper.WfInstanceMapper;
import com.shi.plugin.workflow.mapper.WfVersionMapper;
import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.PageResult;
import com.shi.saas.common.api.ShiException;
import com.shi.saas.common.util.Like;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 流程实例:列表、详情(含进度/时间线)、发起、撤回。 */
@Service
public class InstanceService {

    private final WfInstanceMapper instanceMapper;
    private final WfVersionMapper versionMapper;
    private final WorkflowEngine engine;
    private final WorkflowConvert convert;
    private final FlowParser parser;

    public InstanceService(WfInstanceMapper instanceMapper, WfVersionMapper versionMapper,
                           WorkflowEngine engine, WorkflowConvert convert, FlowParser parser) {
        this.instanceMapper = instanceMapper;
        this.versionMapper = versionMapper;
        this.engine = engine;
        this.convert = convert;
        this.parser = parser;
    }

    public PageResult<InstanceResp> page(InstanceQuery query) {
        String keyword = Like.escape(query.keyword());
        LambdaQueryWrapper<WfInstance> wrapper = new LambdaQueryWrapper<WfInstance>()
                .and(keyword != null, w -> w.like(WfInstance::getBusinessKey, keyword)
                        .or().like(WfInstance::getDefName, keyword)
                        .or().like(WfInstance::getStarterName, keyword))
                .eq(query.status() != null && !query.status().isBlank(), WfInstance::getStatus, query.status())
                .eq(query.defKey() != null && !query.defKey().isBlank(), WfInstance::getDefKey, query.defKey())
                .orderByDesc(WfInstance::getStartedAt);
        int current = query.page() == null || query.page() < 1 ? 1 : query.page();
        int size = query.size() == null || query.size() < 1 ? 10 : Math.min(query.size(), 100);
        Page<WfInstance> page = instanceMapper.selectPage(Page.of(current, size), wrapper);
        return new PageResult<>(convert.toInstanceList(page.getRecords()), page.getTotal(),
                page.getCurrent(), page.getSize());
    }

    public InstanceDetailResp detail(Long id) {
        WfInstance instance = require(id);
        FlowDefinition flow = flowOf(instance);
        Set<String> currentNodes = new HashSet<>();
        for (WfToken token : engine.tokens(id)) {
            if (WorkflowStatus.TOKEN_ACTIVE.equals(token.getStatus())
                    || WorkflowStatus.TOKEN_WAITING.equals(token.getStatus())) {
                currentNodes.add(token.getNodeId());
            }
        }
        Set<String> visited = new HashSet<>();
        for (WfOperation operation : engine.operations(id)) {
            if (operation.getNodeId() != null && !WorkflowStatus.ACTION_START.equals(operation.getAction())) {
                visited.add(operation.getNodeId());
            }
        }
        List<NodeStateResp> states = flow.nodes().stream()
                .map(node -> new NodeStateResp(node.id(),
                        currentNodes.contains(node.id()) ? "current"
                                : (visited.contains(node.id()) ? "completed" : "pending")))
                .toList();
        Map<String, Object> variables = parser.readMap(instance.getVariablesJson());
        return new InstanceDetailResp(convert.toResp(instance), parser.write(flow), states,
                convert.toTaskList(engine.tasks(id), instanceMapper::selectById),
                convert.toOperationList(engine.operations(id)), variables);
    }

    /** 业务详情页内嵌流程面板:按业务主键找实例。 */
    public InstanceDetailResp byBiz(String bizType, String bizId) {
        WfInstance instance = engine.findByBiz(bizType, bizId)
                .orElseThrow(() -> new ShiException(CommonErrorCode.NOT_FOUND, "该业务单据还没有发起流程"));
        return detail(instance.getId());
    }

    @Transactional
    public InstanceResp start(StartInstanceReq req) {
        if (req.defKey() == null || req.defKey().isBlank()) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "请选择要发起的流程");
        }
        WfInstance instance = engine.start(req.defKey(), req.businessKey(), req.bizType(),
                req.bizId(), req.variables());
        return convert.toResp(instance);
    }

    @Transactional
    public void withdraw(Long id, String reason) {
        WfInstance instance = require(id);
        engine.withdraw(instance, reason);
    }

    public WfInstance require(Long id) {
        WfInstance instance = instanceMapper.selectById(id);
        if (instance == null) {
            throw new ShiException(CommonErrorCode.NOT_FOUND, "流程实例不存在");
        }
        return instance;
    }

    private FlowDefinition flowOf(WfInstance instance) {
        WfVersion version = versionMapper.selectOne(new LambdaQueryWrapper<WfVersion>()
                .eq(WfVersion::getDefinitionId, instance.getDefinitionId())
                .eq(WfVersion::getDefVersion, instance.getDefVersion()));
        if (version == null) {
            throw new ShiException(CommonErrorCode.NOT_FOUND, "流程版本快照丢失");
        }
        return parser.parse(version.getFlowJson());
    }
}
