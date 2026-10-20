package com.shi.saas.module.system.controller;

import com.shi.saas.common.api.R;
import com.shi.saas.framework.audit.AuditLog;
import com.shi.saas.framework.audit.OpType;
import com.shi.saas.framework.securitycheck.SecurityCheckReport;
import com.shi.saas.framework.securitycheck.SecurityCheckService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 安全体检(架构文档第 12 节):实时执行,不存库。报告会暴露部署的薄弱点,所以每次执行都写审计。 */
@RestController
@RequestMapping("/api/v1/system/security-check")
public class SecurityCheckController {

    private final SecurityCheckService service;

    public SecurityCheckController(SecurityCheckService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("@ss.has('system:security-check:view')")
    @AuditLog(module = "安全体检", action = "执行安全体检", type = OpType.OTHER)
    public R<SecurityCheckReport> run() {
        return R.ok(service.run());
    }
}
