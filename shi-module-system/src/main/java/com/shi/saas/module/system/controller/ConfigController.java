package com.shi.saas.module.system.controller;

import com.shi.saas.framework.audit.AuditLog;
import com.shi.saas.framework.audit.OpType;
import com.shi.saas.common.api.PageResult;
import com.shi.saas.common.api.R;
import com.shi.saas.module.system.dto.config.ConfigCreateReq;
import com.shi.saas.module.system.dto.config.ConfigQuery;
import com.shi.saas.module.system.dto.config.ConfigResp;
import com.shi.saas.module.system.dto.config.ConfigUpdateReq;
import com.shi.saas.module.system.service.ConfigService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 参数配置(租户级)。 */
@RestController
@RequestMapping("/api/v1/system/configs")
public class ConfigController {

    private final ConfigService service;

    public ConfigController(ConfigService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("@ss.has('system:config:list')")
    public R<PageResult<ConfigResp>> page(@Valid @ModelAttribute ConfigQuery query) {
        return R.ok(service.page(query));
    }

    @GetMapping("/{id}")
    @PreAuthorize("@ss.has('system:config:list')")
    public R<ConfigResp> get(@PathVariable Long id) {
        return R.ok(service.get(id));
    }

    @PostMapping
    @PreAuthorize("@ss.has('system:config:create')")
    @AuditLog(module = "参数配置", action = "新增参数", type = OpType.ADD, bizType = "config", bizId = "#result?.data?.id")
    public R<ConfigResp> create(@Valid @RequestBody ConfigCreateReq req) {
        return R.ok(service.create(req));
    }

    @PutMapping("/{id}")
    @PreAuthorize("@ss.has('system:config:update')")
    @AuditLog(module = "参数配置", action = "修改参数", type = OpType.UPDATE, bizType = "config", bizId = "#id")
    public R<ConfigResp> update(@PathVariable Long id, @Valid @RequestBody ConfigUpdateReq req) {
        return R.ok(service.update(id, req));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("@ss.has('system:config:delete')")
    @AuditLog(module = "参数配置", action = "删除参数", type = OpType.DELETE, bizType = "config", bizId = "#id")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok();
    }
}
