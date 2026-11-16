package com.shi.saas.module.system.controller;

import com.shi.saas.common.api.PageResult;
import com.shi.saas.common.api.R;
import com.shi.saas.module.system.dto.audit.AuditLogQuery;
import com.shi.saas.module.system.dto.audit.AuditLogResp;
import com.shi.saas.module.system.dto.audit.HistoryQuery;
import com.shi.saas.module.system.dto.audit.LoginLogQuery;
import com.shi.saas.module.system.dto.audit.LoginLogResp;
import com.shi.saas.module.system.service.AuditQueryService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 审计中心(只读):操作日志、登录日志、业务对象的变更历史。审计记录只能由系统写入,没有任何写接口。 */
@RestController
@RequestMapping("/api/v1/audit")
public class AuditController {

    private final AuditQueryService service;

    public AuditController(AuditQueryService service) {
        this.service = service;
    }

    @GetMapping("/operate-logs")
    @PreAuthorize("@ss.has('audit:operate-log:list')")
    public R<PageResult<AuditLogResp>> pageOperateLogs(@Valid @ModelAttribute AuditLogQuery query) {
        return R.ok(service.pageOperateLogs(query));
    }

    @GetMapping("/operate-logs/{id}")
    @PreAuthorize("@ss.has('audit:operate-log:list')")
    public R<AuditLogResp> getOperateLog(@PathVariable Long id) {
        return R.ok(service.getOperateLog(id));
    }

    @GetMapping("/history")
    @PreAuthorize("@ss.has('audit:history:view')")
    public R<PageResult<AuditLogResp>> history(@Valid @ModelAttribute HistoryQuery query) {
        return R.ok(service.history(query));
    }

    @GetMapping("/login-logs")
    @PreAuthorize("@ss.has('audit:login-log:list')")
    public R<PageResult<LoginLogResp>> pageLoginLogs(@Valid @ModelAttribute LoginLogQuery query) {
        return R.ok(service.pageLoginLogs(query));
    }
}
