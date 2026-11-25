package com.shi.plugin.workflow.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.shi.plugin.workflow.contract.FlowDefinition;
import com.shi.plugin.workflow.contract.FlowIssue;
import com.shi.plugin.workflow.contract.FlowParser;
import com.shi.plugin.workflow.contract.FlowValidator;
import com.shi.plugin.workflow.convert.WorkflowConvert;
import com.shi.plugin.workflow.dto.DefinitionCreateReq;
import com.shi.plugin.workflow.dto.DefinitionDetailResp;
import com.shi.plugin.workflow.dto.DefinitionQuery;
import com.shi.plugin.workflow.dto.DefinitionResp;
import com.shi.plugin.workflow.dto.DefinitionSaveReq;
import com.shi.plugin.workflow.entity.WfDefinition;
import com.shi.plugin.workflow.entity.WfInstance;
import com.shi.plugin.workflow.entity.WfVersion;
import com.shi.plugin.workflow.engine.WorkflowStatus;
import com.shi.plugin.workflow.mapper.WfDefinitionMapper;
import com.shi.plugin.workflow.mapper.WfInstanceMapper;
import com.shi.plugin.workflow.mapper.WfVersionMapper;
import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.PageResult;
import com.shi.saas.common.api.ShiException;
import com.shi.saas.common.util.Like;
import com.shi.saas.framework.audit.AuditContext;
import com.shi.saas.framework.audit.AuditDiff;
import com.shi.saas.framework.security.CurrentUser;
import com.shi.saas.framework.security.ShiPrincipal;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

/**
 * 流程定义与版本。
 *
 * <p>版本规则:草稿只有一条,发布后变成不可变快照;再保存就生成下一条草稿。
 * 实例启动时钉住某个版本号,所以改流程永远不会影响在途单据。
 */
@Service
public class DefinitionService {

    private final WfDefinitionMapper definitionMapper;
    private final WfVersionMapper versionMapper;
    private final WfInstanceMapper instanceMapper;
    private final WorkflowConvert convert;
    private final FlowParser parser;
    private final FlowValidator validator;

    public DefinitionService(WfDefinitionMapper definitionMapper, WfVersionMapper versionMapper,
                             WfInstanceMapper instanceMapper, WorkflowConvert convert,
                             FlowParser parser, FlowValidator validator) {
        this.definitionMapper = definitionMapper;
        this.versionMapper = versionMapper;
        this.instanceMapper = instanceMapper;
        this.convert = convert;
        this.parser = parser;
        this.validator = validator;
    }

    public PageResult<DefinitionResp> page(DefinitionQuery query) {
        String keyword = Like.escape(query.keyword());
        LambdaQueryWrapper<WfDefinition> wrapper = new LambdaQueryWrapper<WfDefinition>()
                .and(keyword != null, w -> w.like(WfDefinition::getName, keyword)
                        .or().like(WfDefinition::getDefKey, keyword))
                .eq(query.status() != null, WfDefinition::getStatus, query.status())
                .orderByDesc(WfDefinition::getUpdatedAt);
        Page<WfDefinition> page = definitionMapper.selectPage(pageOf(query.page(), query.size()), wrapper);
        return new PageResult<>(convert.toDefinitionList(page.getRecords()), page.getTotal(),
                page.getCurrent(), page.getSize());
    }

    /** 设计器左上角的下拉:只列出可设计的流程。 */
    public List<DefinitionResp> options() {
        List<WfDefinition> list = definitionMapper.selectList(new LambdaQueryWrapper<WfDefinition>()
                .orderByDesc(WfDefinition::getUpdatedAt)
                .last("LIMIT 200"));
        return convert.toDefinitionList(list);
    }

    public DefinitionDetailResp detail(Long id) {
        WfDefinition definition = require(id);
        WfVersion draft = latestVersion(id, 0);
        WfVersion published = definition.getPublishedVersion() == null ? null
                : versionMapper.selectOne(new LambdaQueryWrapper<WfVersion>()
                .eq(WfVersion::getDefinitionId, id)
                .eq(WfVersion::getDefVersion, definition.getPublishedVersion()));

        String currentJson = draft != null ? draft.getFlowJson() : (published != null ? published.getFlowJson() : null);
        String publishedJson = published == null ? null : published.getFlowJson();
        List<FlowIssue> issues = parseIssues(currentJson);
        return new DefinitionDetailResp(convert.toResp(definition), currentJson, publishedJson, issues);
    }

    @Transactional
    public DefinitionResp create(DefinitionCreateReq req) {
        WfDefinition definition = new WfDefinition();
        definition.setDefKey(req.key().trim());
        definition.setName(req.name().trim());
        definition.setCategory(req.category());
        definition.setRemark(req.remark());
        definition.setStatus(0);
        definition.setLatestVersion(0);
        try {
            definitionMapper.insert(definition);
        } catch (DuplicateKeyException e) {
            throw new ShiException(CommonErrorCode.CONFLICT, "流程 key 已存在:" + req.key());
        }
        AuditContext.bizId(definition.getId());
        AuditContext.changes(AuditDiff.of(null, definition));

        if (req.flowJson() != null && !req.flowJson().isBlank()) {
            validateOrThrow(req.flowJson());
            WfVersion version = new WfVersion();
            version.setDefinitionId(definition.getId());
            version.setDefVersion(1);
            version.setStatus(0);
            version.setFlowJson(normalize(req.flowJson()));
            versionMapper.insert(version);
            definition.setLatestVersion(1);
            definitionMapper.updateById(definition);
        }
        return convert.toResp(definition);
    }

    @Transactional
    public DefinitionResp save(Long id, DefinitionSaveReq req) {
        WfDefinition definition = require(id);
        WfDefinition before = require(id);
        if (req.name() != null && !req.name().isBlank()) {
            definition.setName(req.name().trim());
        }
        if (req.category() != null) {
            definition.setCategory(req.category());
        }
        if (req.remark() != null) {
            definition.setRemark(req.remark());
        }

        if (req.flowJson() != null && !req.flowJson().isBlank()) {
            // 草稿只要求 JSON 可解析:半成品也要能存,校验留到发布时做
            String json = normalize(req.flowJson());
            WfVersion latest = latestVersion(id, null);
            if (latest != null && latest.getStatus() == 0) {
                latest.setFlowJson(json);
                versionMapper.updateById(latest);
            } else {
                int next = latest == null ? 1 : latest.getDefVersion() + 1;
                WfVersion version = new WfVersion();
                version.setDefinitionId(id);
                version.setDefVersion(next);
                version.setStatus(0);
                version.setFlowJson(json);
                versionMapper.insert(version);
                definition.setLatestVersion(next);
            }
        }
        definitionMapper.updateById(definition);
        WfDefinition after = require(id);
        AuditContext.changes(AuditDiff.of(before, after));
        return convert.toResp(after);
    }

    /** 发布:把当前草稿冻结成快照,并切到它。 */
    @Transactional
    public DefinitionResp publish(Long id) {
        WfDefinition definition = require(id);
        WfVersion draft = latestVersion(id, 0);
        if (draft == null) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "没有可发布的草稿,请先在设计器里保存");
        }
        validateOrThrow(draft.getFlowJson());

        WfVersion before = draft;
        draft.setStatus(1);
        draft.setPublishedAt(now());
        ShiPrincipal principal = CurrentUser.principal().orElse(null);
        draft.setPublishedBy(principal == null ? null : principal.userId());
        versionMapper.updateById(draft);

        definition.setPublishedVersion(draft.getDefVersion());
        definition.setStatus(1);
        definitionMapper.updateById(definition);
        AuditContext.bizId(definition.getId());
        AuditContext.changes(AuditDiff.of(before, draft));
        return convert.toResp(definition);
    }

    @Transactional
    public void delete(Long id) {
        WfDefinition definition = require(id);
        long running = instanceMapper.selectCount(new LambdaQueryWrapper<WfInstance>()
                .eq(WfInstance::getDefinitionId, id)
                .eq(WfInstance::getStatus, WorkflowStatus.RUNNING));
        if (running > 0) {
            throw new ShiException(CommonErrorCode.CONFLICT,
                    "还有 " + running + " 个流程正在运行,不能删除定义");
        }
        definitionMapper.deleteById(id);
        AuditContext.bizId(id);
        AuditContext.changes(AuditDiff.of(definition, null));
    }

    /** 给业务模块用的:按 key 找已发布定义。 */
    public WfDefinition requirePublished(String defKey) {
        WfDefinition definition = definitionMapper.selectOne(new LambdaQueryWrapper<WfDefinition>()
                .eq(WfDefinition::getDefKey, defKey)
                .eq(WfDefinition::getStatus, 1));
        if (definition == null || definition.getPublishedVersion() == null) {
            throw new ShiException(CommonErrorCode.NOT_FOUND, "流程不存在或未发布:" + defKey);
        }
        return definition;
    }

    public WfDefinition require(Long id) {
        WfDefinition definition = definitionMapper.selectById(id);
        if (definition == null) {
            throw new ShiException(CommonErrorCode.NOT_FOUND, "流程定义不存在");
        }
        return definition;
    }

    private WfVersion latestVersion(Long definitionId, Integer status) {
        LambdaQueryWrapper<WfVersion> wrapper = new LambdaQueryWrapper<WfVersion>()
                .eq(WfVersion::getDefinitionId, definitionId)
                .eq(status != null, WfVersion::getStatus, status)
                .orderByDesc(WfVersion::getDefVersion)
                .last("LIMIT 1");
        return versionMapper.selectOne(wrapper);
    }

    private void validateOrThrow(String json) {
        try {
            FlowDefinition flow = parser.parse(json);
            validator.validateOrThrow(flow);
        } catch (IllegalArgumentException e) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, e.getMessage());
        }
    }

    private String normalize(String json) {
        try {
            return parser.write(parser.parse(json));
        } catch (IllegalArgumentException e) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, e.getMessage());
        }
    }

    private List<FlowIssue> parseIssues(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return validator.validate(parser.parse(json));
        } catch (IllegalArgumentException e) {
            return List.of(FlowIssue.ofFlow(e.getMessage()));
        }
    }

    private Page<WfDefinition> pageOf(Integer page, Integer size) {
        int current = page == null || page < 1 ? 1 : page;
        int limit = size == null || size < 1 ? 10 : Math.min(size, 100);
        return Page.of(current, limit);
    }

    private LocalDateTime now() {
        return LocalDateTime.now(ZoneOffset.UTC);
    }
}
