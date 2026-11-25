package com.shi.plugin.workflow.engine;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.shi.plugin.workflow.contract.FlowDefinition;
import com.shi.plugin.workflow.contract.FlowEdge;
import com.shi.plugin.workflow.contract.FlowNode;
import com.shi.plugin.workflow.contract.FlowParser;
import com.shi.plugin.workflow.contract.FlowValidator;
import com.shi.plugin.workflow.contract.NodeType;
import com.shi.plugin.workflow.entity.WfBinding;
import com.shi.plugin.workflow.entity.WfDefinition;
import com.shi.plugin.workflow.entity.WfInstance;
import com.shi.plugin.workflow.entity.WfOperation;
import com.shi.plugin.workflow.entity.WfTask;
import com.shi.plugin.workflow.entity.WfToken;
import com.shi.plugin.workflow.entity.WfVersion;
import com.shi.plugin.workflow.mapper.WfBindingMapper;
import com.shi.plugin.workflow.mapper.WfDefinitionMapper;
import com.shi.plugin.workflow.mapper.WfInstanceMapper;
import com.shi.plugin.workflow.mapper.WfOperationMapper;
import com.shi.plugin.workflow.mapper.WfTaskMapper;
import com.shi.plugin.workflow.mapper.WfTokenMapper;
import com.shi.plugin.workflow.mapper.WfVersionMapper;
import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.ShiException;
import com.shi.saas.framework.security.CurrentUser;
import com.shi.saas.framework.security.ShiPrincipal;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 自研轻量工作流引擎。
 *
 * <p>它只做四件事:<b>解析契约、推进令牌、创建待办、回调业务</b>。
 * 没有 BPMN 全量语义,也没有"流程引擎必须是个独立服务"的包袱——这样它才能作为一个插件被塞进任何
 * Spring Boot 项目里。真正的复杂编排(会签、子流程、补偿)留给后续按需扩展,扩展点已经留好。
 *
 * <p>执行模型:token 在节点间流动。到 userTask 就停(生成待办并等待),到 serviceTask 就执行并继续,
 * 到网关就分叉/汇聚。一个实例可以有多个 token(并行分支),实例结束的条件是"没有活动 token 且没有待办"。
 */
@Service
public class WorkflowEngine {

    private static final int MAX_DEPTH = 200;

    private final WfDefinitionMapper definitionMapper;
    private final WfVersionMapper versionMapper;
    private final WfInstanceMapper instanceMapper;
    private final WfTokenMapper tokenMapper;
    private final WfTaskMapper taskMapper;
    private final WfOperationMapper operationMapper;
    private final WfBindingMapper bindingMapper;
    private final FlowParser parser;
    private final FlowValidator validator;
    private final ExpressionEvaluator evaluator;
    private final AssigneeResolver assigneeResolver;
    private final BizActionDispatcher dispatcher;
    private final ObjectProvider<NodeHandler> nodeHandlers;

    public WorkflowEngine(WfDefinitionMapper definitionMapper,
                          WfVersionMapper versionMapper,
                          WfInstanceMapper instanceMapper,
                          WfTokenMapper tokenMapper,
                          WfTaskMapper taskMapper,
                          WfOperationMapper operationMapper,
                          WfBindingMapper bindingMapper,
                          FlowParser parser,
                          FlowValidator validator,
                          ExpressionEvaluator evaluator,
                          AssigneeResolver assigneeResolver,
                          BizActionDispatcher dispatcher,
                          ObjectProvider<NodeHandler> nodeHandlers) {
        this.definitionMapper = definitionMapper;
        this.versionMapper = versionMapper;
        this.instanceMapper = instanceMapper;
        this.tokenMapper = tokenMapper;
        this.taskMapper = taskMapper;
        this.operationMapper = operationMapper;
        this.bindingMapper = bindingMapper;
        this.parser = parser;
        this.validator = validator;
        this.evaluator = evaluator;
        this.assigneeResolver = assigneeResolver;
        this.dispatcher = dispatcher;
        this.nodeHandlers = nodeHandlers;
    }

    // ============================ 对外入口 ============================

    /** 按已发布版本启动流程。业务模块在自己的事务里调用,单据与流程同生共死。 */
    @Transactional
    public WfInstance start(String defKey, String businessKey, String bizType, String bizId,
                            Map<String, Object> variables) {
        WfDefinition definition = definitionMapper.selectOne(new LambdaQueryWrapper<WfDefinition>()
                .eq(WfDefinition::getDefKey, defKey)
                .eq(WfDefinition::getStatus, 1));
        if (definition == null) {
            throw new ShiException(CommonErrorCode.NOT_FOUND, "流程不存在或未发布:" + defKey);
        }
        if (definition.getPublishedVersion() == null) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "流程尚未发布,不能发起:" + defKey);
        }
        WfVersion version = versionMapper.selectOne(new LambdaQueryWrapper<WfVersion>()
                .eq(WfVersion::getDefinitionId, definition.getId())
                .eq(WfVersion::getDefVersion, definition.getPublishedVersion()));
        if (version == null) {
            throw new ShiException(CommonErrorCode.NOT_FOUND, "流程版本快照丢失:" + defKey);
        }
        FlowDefinition flow = parseAndValidate(version.getFlowJson());

        ShiPrincipal principal = CurrentUser.principal().orElse(null);
        Map<String, Object> vars = new HashMap<>(variables == null ? Map.of() : variables);

        WfInstance instance = new WfInstance();
        instance.setDefinitionId(definition.getId());
        instance.setDefKey(definition.getDefKey());
        instance.setDefName(definition.getName());
        instance.setDefVersion(version.getDefVersion());
        instance.setBusinessKey(businessKey);
        instance.setBizType(bizType);
        instance.setBizId(bizId);
        instance.setStatus(WorkflowStatus.RUNNING);
        instance.setVariablesJson(parser.writeJson(vars));
        instance.setStarterId(principal == null ? null : principal.userId());
        instance.setStarterName(displayName(principal));
        instance.setStartedAt(now());
        instanceMapper.insert(instance);

        if (bizType != null && !bizType.isBlank() && bizId != null && !bizId.isBlank()) {
            bind(instance, bizType, bizId);
        }
        log(instance.getId(), null, null, null, WorkflowStatus.ACTION_START,
                displayName(principal), variables == null ? null : parser.writeJson(variables), "发起流程");

        FlowNode startNode = flow.startNode();
        WfToken token = newToken(instance.getId(), startNode.id(), null);
        drive(instance, flow, token, vars, 0);

        refreshCurrentNodes(instance);
        syncBinding(instance);
        return instance;
    }

    /** 办理任务。APPROVE 沿出边继续;REJECT 直接终止实例(可在扩展里改成"退回上一节点")。 */
    @Transactional
    public WfInstance completeTask(WfTask task, String outcome, String comment, Map<String, Object> newVariables) {
        if (!WorkflowStatus.TASK_PENDING.equals(task.getStatus())) {
            throw new ShiException(CommonErrorCode.CONFLICT, "任务已被处理:" + task.getNodeName());
        }
        WfInstance instance = requireInstance(task.getInstanceId());
        if (!WorkflowStatus.RUNNING.equals(instance.getStatus())) {
            throw new ShiException(CommonErrorCode.CONFLICT, "流程已结束,不能再办理");
        }
        FlowDefinition flow = flowOf(instance);
        Map<String, Object> vars = parser.readMap(instance.getVariablesJson());
        if (newVariables != null) {
            vars.putAll(newVariables);
        }
        ShiPrincipal principal = CurrentUser.principal().orElse(null);
        String operatorName = displayName(principal);

        String finalOutcome = WorkflowStatus.OUTCOME_REJECT.equals(outcome)
                ? WorkflowStatus.OUTCOME_REJECT : WorkflowStatus.OUTCOME_APPROVE;
        task.setStatus(WorkflowStatus.OUTCOME_REJECT.equals(finalOutcome)
                ? WorkflowStatus.TASK_REJECTED : WorkflowStatus.TASK_COMPLETED);
        task.setOutcome(finalOutcome);
        task.setCommentText(comment);
        task.setCompletedAt(now());
        task.setCompletedBy(principal == null ? null : principal.userId());
        task.setCompletedName(operatorName);
        if (taskMapper.updateById(task) == 0) {
            throw new ShiException(CommonErrorCode.CONFLICT, "任务已被他人处理:" + task.getNodeName());
        }

        FlowNode node = flow.requireNode(task.getNodeId());
        if (WorkflowStatus.OUTCOME_REJECT.equals(finalOutcome)) {
            log(instance.getId(), task.getId(), node.id(), node.name(), WorkflowStatus.ACTION_REJECT,
                    operatorName, comment, "驳回:" + node.name());
            dispatch(instance, node, task.getId(), "onReject", vars, comment);
            terminate(instance, WorkflowStatus.REJECTED, operatorName, comment);
            return instance;
        }

        log(instance.getId(), task.getId(), node.id(), node.name(), WorkflowStatus.ACTION_APPROVE,
                operatorName, comment, "通过:" + node.name());
        dispatch(instance, node, task.getId(), "onComplete", vars, comment);

        instance.setVariablesJson(parser.writeJson(vars));
        updateInstance(instance);

        WfToken token = tokenMapper.selectById(task.getTokenId());
        if (token == null) {
            throw new ShiException(CommonErrorCode.INTERNAL_ERROR, "任务对应的执行令牌丢失");
        }
        token.setStatus(WorkflowStatus.TOKEN_ACTIVE);
        updateToken(token);
        advance(instance, flow, token, node, vars, 0);

        refreshCurrentNodes(instance);
        syncBinding(instance);
        return instance;
    }

    /** 撤回:只有发起人能撤回,且流程还在运行。 */
    @Transactional
    public WfInstance withdraw(WfInstance instance, String reason) {
        if (!WorkflowStatus.RUNNING.equals(instance.getStatus())) {
            throw new ShiException(CommonErrorCode.CONFLICT, "只有运行中的流程可以撤回");
        }
        ShiPrincipal principal = CurrentUser.principal().orElse(null);
        if (principal != null && instance.getStarterId() != null
                && !instance.getStarterId().equals(principal.userId())) {
            throw new ShiException(CommonErrorCode.FORBIDDEN, "只有发起人可以撤回");
        }
        String operatorName = displayName(principal);
        List<String> currentNodeIds = activeNodeIds(instance.getId());
        FlowDefinition flow = flowOf(instance);
        cancelOpen(instance.getId());
        instance.setStatus(WorkflowStatus.WITHDRAWN);
        instance.setEndedAt(now());
        instance.setCurrentNodes(null);
        updateInstance(instance);

        for (String nodeId : currentNodeIds) {
            flow.findNode(nodeId).ifPresent(node ->
                    dispatch(instance, node, null, "onWithdraw", parser.readMap(instance.getVariablesJson()), reason));
        }
        log(instance.getId(), null, null, null, WorkflowStatus.ACTION_WITHDRAW, operatorName, reason, "撤回流程");
        syncBinding(instance);
        return instance;
    }

    // ============================ 令牌推进 ============================

    private void drive(WfInstance instance, FlowDefinition flow, WfToken token,
                       Map<String, Object> vars, int depth) {
        token.setStatus(WorkflowStatus.TOKEN_ACTIVE);
        updateToken(token);
        processNode(instance, flow, token, vars, depth);
    }

    private void processNode(WfInstance instance, FlowDefinition flow, WfToken token,
                             Map<String, Object> vars, int depth) {
        if (depth > MAX_DEPTH) {
            throw new ShiException(CommonErrorCode.CONFLICT,
                    "流程执行超过 " + MAX_DEPTH + " 步,可能存在死循环:" + instance.getDefName());
        }
        FlowNode node = flow.requireNode(token.getNodeId());
        String type = node.type();

        if (NodeType.USER_TASK.value().equals(type)) {
            WfTask task = createTask(instance, node, token, vars);
            dispatch(instance, node, task.getId(), "onEnter", vars, null);
            token.setStatus(WorkflowStatus.TOKEN_WAITING);
            updateToken(token);
            return;
        }

        log(instance.getId(), null, node.id(), node.name(), WorkflowStatus.ACTION_ENTER, null, null,
                "进入节点:" + node.name());
        dispatch(instance, node, null, "onEnter", vars, null);

        switch (type) {
            case "start" -> advance(instance, flow, token, node, vars, depth);
            case "end" -> {
                token.setStatus(WorkflowStatus.TOKEN_COMPLETED);
                updateToken(token);
                checkDone(instance, flow, vars);
            }
            case "serviceTask" -> {
                runService(instance, node, vars);
                advance(instance, flow, token, node, vars, depth);
            }
            case "exclusiveGateway" -> {
                FlowEdge edge = chooseEdge(instance, flow, node, vars);
                moveToken(instance, flow, token, edge.target(), vars, depth);
            }
            case "parallelGateway" -> {
                if (join(instance, flow, node, token)) {
                    advance(instance, flow, token, node, vars, depth);
                }
            }
            default -> {
                NodeHandler handler = handlerOf(type);
                NodeSignal signal = handler.execute(new NodeContext(instance, node, flow, vars,
                        token.getId(), null, null));
                switch (signal) {
                    case ADVANCE -> advance(instance, flow, token, node, vars, depth);
                    case WAIT -> {
                        token.setStatus(WorkflowStatus.TOKEN_WAITING);
                        updateToken(token);
                    }
                    case COMPLETE -> {
                        token.setStatus(WorkflowStatus.TOKEN_COMPLETED);
                        updateToken(token);
                        checkDone(instance, flow, vars);
                    }
                }
            }
        }
    }

    /** 沿所有出边前进;多于一条出边时复制令牌(并行分叉)。 */
    private void advance(WfInstance instance, FlowDefinition flow, WfToken token, FlowNode node,
                         Map<String, Object> vars, int depth) {
        List<FlowEdge> outgoing = flow.outgoing(node.id());
        if (outgoing.isEmpty()) {
            token.setStatus(WorkflowStatus.TOKEN_COMPLETED);
            updateToken(token);
            checkDone(instance, flow, vars);
            return;
        }
        for (int i = 0; i < outgoing.size(); i++) {
            WfToken branch = i == 0 ? token : newToken(instance.getId(), token.getNodeId(), token.getId());
            moveToken(instance, flow, branch, outgoing.get(i).target(), vars, depth);
        }
    }

    private void moveToken(WfInstance instance, FlowDefinition flow, WfToken token, String targetNodeId,
                           Map<String, Object> vars, int depth) {
        token.setNodeId(targetNodeId);
        token.setStatus(WorkflowStatus.TOKEN_ACTIVE);
        token.setArrivedAt(now());
        updateToken(token);
        processNode(instance, flow, token, vars, depth + 1);
    }

    /** 排他网关:按顺序取第一个条件为真的分支,都不满足走默认分支。 */
    private FlowEdge chooseEdge(WfInstance instance, FlowDefinition flow, FlowNode node,
                                Map<String, Object> vars) {
        FlowEdge defaultEdge = null;
        for (FlowEdge edge : flow.outgoing(node.id())) {
            if (edge.isDefault()) {
                defaultEdge = edge;
                continue;
            }
            if (edge.condition().isBlank()) {
                throw new ShiException(CommonErrorCode.BAD_REQUEST,
                        "排他网关的分支缺少条件:" + node.name());
            }
            if (evaluator.evaluate(edge.condition(), vars, instance.getStarterId(),
                    instance.getBizType(), instance.getBizId())) {
                return edge;
            }
        }
        if (defaultEdge != null) {
            return defaultEdge;
        }
        throw new ShiException(CommonErrorCode.BAD_REQUEST,
                "没有满足条件的分支,且未配置默认分支:" + node.name());
    }

    /** 并行汇聚:等所有入边的令牌都到齐,合成一个再继续。 */
    private boolean join(WfInstance instance, FlowDefinition flow, FlowNode node, WfToken token) {
        int incoming = flow.incoming(node.id()).size();
        if (incoming <= 1) {
            return true;
        }
        List<WfToken> atNode = tokenMapper.selectList(new LambdaQueryWrapper<WfToken>()
                .eq(WfToken::getInstanceId, instance.getId())
                .eq(WfToken::getNodeId, node.id())
                .in(WfToken::getStatus, WorkflowStatus.TOKEN_ACTIVE, WorkflowStatus.TOKEN_WAITING));
        if (atNode.size() < incoming) {
            token.setStatus(WorkflowStatus.TOKEN_WAITING);
            updateToken(token);
            return false;
        }
        for (WfToken other : atNode) {
            if (!other.getId().equals(token.getId())) {
                tokenMapper.update(null, new LambdaUpdateWrapper<WfToken>()
                        .eq(WfToken::getId, other.getId())
                        .set(WfToken::getStatus, WorkflowStatus.TOKEN_CANCELLED));
            }
        }
        return true;
    }

    private void checkDone(WfInstance instance, FlowDefinition flow, Map<String, Object> vars) {
        long openTokens = tokenMapper.selectCount(new LambdaQueryWrapper<WfToken>()
                .eq(WfToken::getInstanceId, instance.getId())
                .in(WfToken::getStatus, WorkflowStatus.TOKEN_ACTIVE, WorkflowStatus.TOKEN_WAITING));
        long openTasks = taskMapper.selectCount(new LambdaQueryWrapper<WfTask>()
                .eq(WfTask::getInstanceId, instance.getId())
                .eq(WfTask::getStatus, WorkflowStatus.TASK_PENDING));
        if (openTokens > 0 || openTasks > 0) {
            return;
        }
        instance.setStatus(WorkflowStatus.COMPLETED);
        instance.setEndedAt(now());
        instance.setCurrentNodes(null);
        updateInstance(instance);
        log(instance.getId(), null, null, null, WorkflowStatus.ACTION_COMPLETE, null, null, "流程结束");
        syncBinding(instance);
    }

    // ============================ 任务与回调 ============================

    private WfTask createTask(WfInstance instance, FlowNode node, WfToken token,
                              Map<String, Object> vars) {
        ResolvedAssignee assignee = assigneeResolver.resolve(node, instance.getStarterId(),
                instance.getStarterName(), vars, evaluator);
        WfTask task = new WfTask();
        task.setInstanceId(instance.getId());
        task.setTokenId(token.getId());
        task.setNodeId(node.id());
        task.setNodeName(node.name());
        task.setTaskName(node.str("taskName", node.name()));
        task.setAssigneeId(assignee.assigneeId());
        task.setAssigneeName(assignee.assigneeName());
        task.setAssigneeExpr(assignee.assigneeExpr());
        task.setFormKey(node.str("formKey", null));
        task.setStatus(WorkflowStatus.TASK_PENDING);
        int dueHours = node.intValue("dueInHours", 0);
        if (dueHours > 0) {
            task.setDueAt(now().plusHours(dueHours));
        }
        taskMapper.insert(task);
        return task;
    }

    private void runService(WfInstance instance, FlowNode node, Map<String, Object> vars) {
        String action = node.str("action", "").trim();
        if (action.isEmpty()) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "服务节点缺少 action:" + node.name());
        }
        dispatcher.dispatch(action, new BizActionContext(instance.getId(), null, node.id(), node.name(),
                "onEnter", instance.getBizType(), instance.getBizId(), instance.getBusinessKey(),
                vars, null, null, null));
    }

    private void dispatch(WfInstance instance, FlowNode node, Long taskId, String action,
                          Map<String, Object> vars, String comment) {
        Object raw = node.props().get("bizActions");
        if (!(raw instanceof Map<?, ?> actions)) {
            return;
        }
        Object ref = actions.get(action);
        if (ref == null || String.valueOf(ref).isBlank()) {
            return;
        }
        ShiPrincipal principal = CurrentUser.principal().orElse(null);
        dispatcher.dispatch(String.valueOf(ref), new BizActionContext(instance.getId(), taskId, node.id(),
                node.name(), action, instance.getBizType(), instance.getBizId(), instance.getBusinessKey(),
                vars, principal == null ? null : principal.userId(), displayName(principal), comment));
    }

    // ============================ 收尾 ============================

    private void terminate(WfInstance instance, String status, String operatorName, String comment) {
        cancelOpen(instance.getId());
        instance.setStatus(status);
        instance.setEndedAt(now());
        instance.setCurrentNodes(null);
        updateInstance(instance);
        log(instance.getId(), null, null, null,
                WorkflowStatus.ACTION_REJECT.equals(status) ? WorkflowStatus.ACTION_REJECT
                        : WorkflowStatus.ACTION_CANCEL,
                operatorName, comment, "流程终止:" + status);
        syncBinding(instance);
    }

    private void cancelOpen(Long instanceId) {
        taskMapper.update(null, new LambdaUpdateWrapper<WfTask>()
                .eq(WfTask::getInstanceId, instanceId)
                .eq(WfTask::getStatus, WorkflowStatus.TASK_PENDING)
                .set(WfTask::getStatus, WorkflowStatus.TASK_CANCELLED));
        tokenMapper.update(null, new LambdaUpdateWrapper<WfToken>()
                .eq(WfToken::getInstanceId, instanceId)
                .in(WfToken::getStatus, WorkflowStatus.TOKEN_ACTIVE, WorkflowStatus.TOKEN_WAITING)
                .set(WfToken::getStatus, WorkflowStatus.TOKEN_CANCELLED));
    }

    /** 流程状态单向同步到绑定表;业务表本身由业务模块自己改,引擎绝不越界写业务表。 */
    private void syncBinding(WfInstance instance) {
        WfBinding binding = bindingMapper.selectOne(new LambdaQueryWrapper<WfBinding>()
                .eq(WfBinding::getInstanceId, instance.getId()));
        if (binding == null) {
            return;
        }
        bindingMapper.update(null, new LambdaUpdateWrapper<WfBinding>()
                .eq(WfBinding::getId, binding.getId())
                .set(WfBinding::getBizStatus, instance.getStatus()));
    }

    private void bind(WfInstance instance, String bizType, String bizId) {
        WfBinding binding = new WfBinding();
        binding.setBizType(bizType);
        binding.setBizId(bizId);
        binding.setInstanceId(instance.getId());
        binding.setBizStatus(WorkflowStatus.RUNNING);
        bindingMapper.insert(binding);
    }

    private void refreshCurrentNodes(WfInstance instance) {
        List<String> nodeIds = activeNodeIds(instance.getId());
        FlowDefinition flow = flowOf(instance);
        String names = nodeIds.stream()
                .map(id -> flow.findNode(id).map(FlowNode::name).orElse(id))
                .collect(Collectors.joining(","));
        instanceMapper.update(null, new LambdaUpdateWrapper<WfInstance>()
                .eq(WfInstance::getId, instance.getId())
                .set(WfInstance::getCurrentNodes, names.isBlank() ? null : names)
                .set(WfInstance::getUpdatedAt, now()));
        instance.setCurrentNodes(names.isBlank() ? null : names);
    }

    /** 实例更新同样走显式 wrapper:一次事务里可能多次改状态,不参与乐观锁的版本竞争。 */
    private void updateInstance(WfInstance instance) {
        instanceMapper.update(null, new LambdaUpdateWrapper<WfInstance>()
                .eq(WfInstance::getId, instance.getId())
                .set(WfInstance::getStatus, instance.getStatus())
                .set(WfInstance::getEndedAt, instance.getEndedAt())
                .set(WfInstance::getCurrentNodes, instance.getCurrentNodes())
                .set(WfInstance::getVariablesJson, instance.getVariablesJson())
                .set(WfInstance::getUpdatedAt, now()));
    }

    private List<String> activeNodeIds(Long instanceId) {
        return tokenMapper.selectList(new LambdaQueryWrapper<WfToken>()
                        .eq(WfToken::getInstanceId, instanceId)
                        .in(WfToken::getStatus, WorkflowStatus.TOKEN_ACTIVE, WorkflowStatus.TOKEN_WAITING))
                .stream().map(WfToken::getNodeId).distinct().toList();
    }

    private FlowDefinition flowOf(WfInstance instance) {
        WfVersion version = versionMapper.selectOne(new LambdaQueryWrapper<WfVersion>()
                .eq(WfVersion::getDefinitionId, instance.getDefinitionId())
                .eq(WfVersion::getDefVersion, instance.getDefVersion()));
        if (version == null) {
            throw new ShiException(CommonErrorCode.NOT_FOUND,
                    "流程版本快照丢失:" + instance.getDefKey() + "#" + instance.getDefVersion());
        }
        return parser.parse(version.getFlowJson());
    }

    private WfToken newToken(Long instanceId, String nodeId, Long parentTokenId) {
        WfToken token = new WfToken();
        token.setInstanceId(instanceId);
        token.setNodeId(nodeId);
        token.setStatus(WorkflowStatus.TOKEN_ACTIVE);
        token.setParentTokenId(parentTokenId);
        token.setArrivedAt(now());
        tokenMapper.insert(token);
        return token;
    }

    /** 令牌更新走显式 wrapper,避免乐观锁在"同一事务里连续推进多个节点"时互相打架。 */
    private void updateToken(WfToken token) {
        tokenMapper.update(null, new LambdaUpdateWrapper<WfToken>()
                .eq(WfToken::getId, token.getId())
                .set(WfToken::getNodeId, token.getNodeId())
                .set(WfToken::getStatus, token.getStatus())
                .set(WfToken::getArrivedAt, token.getArrivedAt())
                .set(WfToken::getUpdatedAt, now()));
    }

    private WfInstance requireInstance(Long instanceId) {
        WfInstance instance = instanceMapper.selectById(instanceId);
        if (instance == null) {
            throw new ShiException(CommonErrorCode.NOT_FOUND, "流程实例不存在");
        }
        return instance;
    }

    private NodeHandler handlerOf(String type) {
        return nodeHandlers.orderedStream()
                .filter(handler -> handler.type().equals(type))
                .findFirst()
                .orElseThrow(() -> new ShiException(CommonErrorCode.BAD_REQUEST,
                        "不支持的节点类型:" + type + "(可注册 NodeHandler 扩展)"));
    }

    private void log(Long instanceId, Long taskId, String nodeId, String nodeName,
                     String action, String operatorName, String comment, String detail) {
        WfOperation operation = new WfOperation();
        operation.setInstanceId(instanceId);
        operation.setTaskId(taskId);
        operation.setNodeId(nodeId);
        operation.setNodeName(nodeName);
        operation.setAction(action);
        ShiPrincipal principal = CurrentUser.principal().orElse(null);
        operation.setOperatorId(principal == null ? null : principal.userId());
        operation.setOperatorName(operatorName == null ? displayName(principal) : operatorName);
        operation.setCommentText(comment == null || comment.length() <= 500 ? comment : comment.substring(0, 500));
        operation.setDetailJson(detail);
        operationMapper.insert(operation);
    }

    private String displayName(ShiPrincipal principal) {
        if (principal == null) {
            return "系统";
        }
        return principal.nickname() == null || principal.nickname().isBlank()
                ? principal.username() : principal.nickname();
    }

    private LocalDateTime now() {
        return LocalDateTime.now(ZoneOffset.UTC);
    }

    /** 给门面层用的只读查询:实例当前待办。 */
    public List<WfTask> pendingTasks(Long instanceId) {
        return taskMapper.selectList(new LambdaQueryWrapper<WfTask>()
                .eq(WfTask::getInstanceId, instanceId)
                .eq(WfTask::getStatus, WorkflowStatus.TASK_PENDING)
                .orderByAsc(WfTask::getCreatedAt));
    }

    public Optional<WfInstance> findByBiz(String bizType, String bizId) {
        WfBinding binding = bindingMapper.selectOne(new LambdaQueryWrapper<WfBinding>()
                .eq(WfBinding::getBizType, bizType)
                .eq(WfBinding::getBizId, bizId));
        if (binding == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(instanceMapper.selectById(binding.getInstanceId()));
    }

    public List<WfTask> candidateTasks() {
        return taskMapper.selectList(new LambdaQueryWrapper<WfTask>()
                .eq(WfTask::getStatus, WorkflowStatus.TASK_PENDING)
                .isNull(WfTask::getAssigneeId)
                .orderByDesc(WfTask::getCreatedAt));
    }

    public List<WfInstance> runningInstancesOf(Long definitionId) {
        return instanceMapper.selectList(new LambdaQueryWrapper<WfInstance>()
                .eq(WfInstance::getDefinitionId, definitionId)
                .eq(WfInstance::getStatus, WorkflowStatus.RUNNING));
    }

    public List<WfOperation> operations(Long instanceId) {
        return operationMapper.selectList(new LambdaQueryWrapper<WfOperation>()
                .eq(WfOperation::getInstanceId, instanceId)
                .orderByAsc(WfOperation::getCreatedAt));
    }

    public List<WfToken> tokens(Long instanceId) {
        return tokenMapper.selectList(new LambdaQueryWrapper<WfToken>()
                .eq(WfToken::getInstanceId, instanceId)
                .orderByAsc(WfToken::getCreatedAt));
    }

    public List<WfTask> tasks(Long instanceId) {
        return taskMapper.selectList(new LambdaQueryWrapper<WfTask>()
                .eq(WfTask::getInstanceId, instanceId)
                .orderByAsc(WfTask::getCreatedAt));
    }

    private FlowDefinition parseAndValidate(String json) {
        try {
            FlowDefinition flow = parser.parse(json);
            validator.validateOrThrow(flow);
            return flow;
        } catch (IllegalArgumentException e) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, e.getMessage());
        }
    }
}
