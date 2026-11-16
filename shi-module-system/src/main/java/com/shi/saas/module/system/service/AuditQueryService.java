package com.shi.saas.module.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.PageResult;
import com.shi.saas.common.api.ShiException;
import com.shi.saas.common.util.Like;
import com.shi.saas.framework.audit.FieldChange;
import com.shi.saas.module.system.dto.audit.AuditLogQuery;
import com.shi.saas.module.system.dto.audit.AuditLogResp;
import com.shi.saas.module.system.dto.audit.HistoryQuery;
import com.shi.saas.module.system.dto.audit.LoginLogQuery;
import com.shi.saas.module.system.dto.audit.LoginLogResp;
import com.shi.saas.module.system.entity.SysAuditLog;
import com.shi.saas.module.system.entity.SysLoginLog;
import com.shi.saas.module.system.mapper.SysAuditLogMapper;
import com.shi.saas.module.system.mapper.SysLoginLogMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

/**
 * 审计查询(只读)。租户隔离由拦截器负责:只能看到本租户的记录;按 id 读取别的租户的记录表现为"不存在"。
 */
@Slf4j
@Service
public class AuditQueryService {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<List<FieldChange>> CHANGES = new TypeReference<>() {
    };

    private final SysAuditLogMapper auditMapper;
    private final SysLoginLogMapper loginMapper;

    public AuditQueryService(SysAuditLogMapper auditMapper, SysLoginLogMapper loginMapper) {
        this.auditMapper = auditMapper;
        this.loginMapper = loginMapper;
    }

    // ------------------------------------------------------------------ 操作日志

    public PageResult<AuditLogResp> pageOperateLogs(AuditLogQuery q) {
        LambdaQueryWrapper<SysAuditLog> wrapper = new LambdaQueryWrapper<SysAuditLog>()
                .like(Like.escape(q.username()) != null, SysAuditLog::getUsername, Like.escape(q.username()))
                .like(Like.escape(q.module()) != null, SysAuditLog::getModule, Like.escape(q.module()))
                .like(Like.escape(q.action()) != null, SysAuditLog::getAction, Like.escape(q.action()))
                .eq(q.opType() != null, SysAuditLog::getOpType, q.opType())
                .eq(notBlank(q.bizType()), SysAuditLog::getBizType, trim(q.bizType()))
                .eq(notBlank(q.bizId()), SysAuditLog::getBizId, trim(q.bizId()))
                .eq(Boolean.TRUE.equals(q.success()), SysAuditLog::getResultCode, 0)
                .ne(Boolean.FALSE.equals(q.success()), SysAuditLog::getResultCode, 0)
                .ge(q.from() != null, SysAuditLog::getCreatedAt, utc(q.from()))
                .lt(q.to() != null, SysAuditLog::getCreatedAt, utc(q.to()))
                .orderByDesc(SysAuditLog::getCreatedAt).orderByDesc(SysAuditLog::getId);
        return toPage(auditMapper.selectPage(Page.of(q.page(), q.size()), wrapper));
    }

    public AuditLogResp getOperateLog(Long id) {
        SysAuditLog row = auditMapper.selectById(id);
        if (row == null) {
            throw new ShiException(CommonErrorCode.NOT_FOUND);
        }
        return view(row);
    }

    /** 某业务对象的变更历史:只含成功且带字段变更的记录,最新在前。 */
    public PageResult<AuditLogResp> history(HistoryQuery q) {
        LambdaQueryWrapper<SysAuditLog> wrapper = new LambdaQueryWrapper<SysAuditLog>()
                .eq(SysAuditLog::getBizType, q.bizType().trim())
                .eq(SysAuditLog::getBizId, q.bizId().trim())
                .eq(SysAuditLog::getResultCode, 0)
                .isNotNull(SysAuditLog::getChanges)
                .orderByDesc(SysAuditLog::getCreatedAt).orderByDesc(SysAuditLog::getId);
        return toPage(auditMapper.selectPage(Page.of(q.page(), q.size()), wrapper));
    }

    // ------------------------------------------------------------------ 登录日志

    public PageResult<LoginLogResp> pageLoginLogs(LoginLogQuery q) {
        LambdaQueryWrapper<SysLoginLog> wrapper = new LambdaQueryWrapper<SysLoginLog>()
                .like(Like.escape(q.username()) != null, SysLoginLog::getUsername, Like.escape(q.username()))
                .eq(notBlank(q.clientIp()), SysLoginLog::getClientIp, trim(q.clientIp()))
                .eq(q.success() != null, SysLoginLog::getSuccess, Boolean.TRUE.equals(q.success()) ? 1 : 0)
                .ge(q.from() != null, SysLoginLog::getCreatedAt, utc(q.from()))
                .lt(q.to() != null, SysLoginLog::getCreatedAt, utc(q.to()))
                .orderByDesc(SysLoginLog::getCreatedAt).orderByDesc(SysLoginLog::getId);
        Page<SysLoginLog> page = loginMapper.selectPage(Page.of(q.page(), q.size()), wrapper);
        return new PageResult<>(page.getRecords().stream().map(AuditQueryService::view).toList(),
                page.getTotal(), page.getCurrent(), page.getSize());
    }

    // ------------------------------------------------------------------ 转换

    private PageResult<AuditLogResp> toPage(Page<SysAuditLog> page) {
        return new PageResult<>(page.getRecords().stream().map(this::view).toList(),
                page.getTotal(), page.getCurrent(), page.getSize());
    }

    private AuditLogResp view(SysAuditLog r) {
        return new AuditLogResp(r.getId(), r.getActorType(), r.getUserId(), r.getUsername(), r.getOnBehalfOf(),
                r.getModule(), r.getAction(), r.getOpType(), r.getBizType(), r.getBizId(),
                r.getHttpMethod(), r.getRequestUri(), readTree(r.getRequestParams()), readChanges(r.getChanges()),
                r.getClientIp(), r.getUserAgent(), r.getTraceId(), r.getResultCode(), r.getErrorMessage(),
                r.getDurationMs(), r.getCreatedAt());
    }

    private static LoginLogResp view(SysLoginLog r) {
        return new LoginLogResp(r.getId(), r.getUserId(), r.getUsername(), Integer.valueOf(1).equals(r.getSuccess()),
                r.getFailReason(), r.getClientIp(), r.getUserAgent(), r.getTraceId(), r.getCreatedAt());
    }

    private JsonNode readTree(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return JSON.readTree(json);
        } catch (JsonProcessingException e) {
            log.warn("审计 requestParams 无法解析", e);
            return null;
        }
    }

    private List<FieldChange> readChanges(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return JSON.readValue(json, CHANGES);
        } catch (JsonProcessingException e) {
            log.warn("审计 changes 无法解析", e);
            return List.of();
        }
    }

    /** 条件为空时 MyBatis-Plus 仍会先求值参数,所以必须容忍 null。 */
    private static LocalDateTime utc(Instant instant) {
        return instant == null ? null : LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }
}
