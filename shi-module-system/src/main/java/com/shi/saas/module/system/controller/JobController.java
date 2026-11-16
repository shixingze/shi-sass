package com.shi.saas.module.system.controller;

import com.shi.saas.common.api.PageResult;
import com.shi.saas.common.api.R;
import com.shi.saas.framework.audit.AuditLog;
import com.shi.saas.framework.audit.OpType;
import com.shi.saas.module.system.dto.job.JobCreateReq;
import com.shi.saas.module.system.dto.job.JobLogQuery;
import com.shi.saas.module.system.dto.job.JobLogResp;
import com.shi.saas.module.system.dto.job.JobMetaResp;
import com.shi.saas.module.system.dto.job.JobQuery;
import com.shi.saas.module.system.dto.job.JobResp;
import com.shi.saas.module.system.dto.job.JobUpdateReq;
import com.shi.saas.module.system.dto.common.StatusReq;
import com.shi.saas.module.system.service.JobService;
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

/** 定时任务管理(平台专属)。 */
@RestController
@RequestMapping("/api/v1/system/jobs")
public class JobController {

    private final JobService service;

    public JobController(JobService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("@ss.has('system:job:list')")
    public R<PageResult<JobResp>> page(@Valid @ModelAttribute JobQuery query) {
        return R.ok(service.page(query));
    }

    /** 任务表单需要的时区与可选处理器。 */
    @GetMapping("/meta")
    @PreAuthorize("@ss.has('system:job:list')")
    public R<JobMetaResp> meta() {
        return R.ok(service.meta());
    }

    @GetMapping("/logs")
    @PreAuthorize("@ss.has('system:job:log')")
    public R<PageResult<JobLogResp>> logs(@Valid @ModelAttribute JobLogQuery query) {
        return R.ok(service.pageLogs(query));
    }

    @GetMapping("/{id}")
    @PreAuthorize("@ss.has('system:job:list')")
    public R<JobResp> get(@PathVariable Long id) {
        return R.ok(service.get(id));
    }

    @PostMapping
    @PreAuthorize("@ss.has('system:job:create')")
    @AuditLog(module = "定时任务", action = "新增任务", type = OpType.ADD, bizType = "job", bizId = "#result?.data?.id")
    public R<JobResp> create(@Valid @RequestBody JobCreateReq req) {
        return R.ok(service.create(req));
    }

    @PutMapping("/{id}")
    @PreAuthorize("@ss.has('system:job:update')")
    @AuditLog(module = "定时任务", action = "修改任务", type = OpType.UPDATE, bizType = "job", bizId = "#id")
    public R<JobResp> update(@PathVariable Long id, @Valid @RequestBody JobUpdateReq req) {
        return R.ok(service.update(id, req));
    }

    @PutMapping("/{id}/status")
    @PreAuthorize("@ss.has('system:job:status')")
    @AuditLog(module = "定时任务", action = "启用/停用任务", type = OpType.UPDATE, bizType = "job", bizId = "#id")
    public R<JobResp> setStatus(@PathVariable Long id, @Valid @RequestBody StatusReq req) {
        return R.ok(service.setStatus(id, req));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("@ss.has('system:job:delete')")
    @AuditLog(module = "定时任务", action = "删除任务", type = OpType.DELETE, bizType = "job", bizId = "#id")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok();
    }

    /** 立即异步执行一次;执行结果在执行日志里查看。 */
    @PostMapping("/{id}/run")
    @PreAuthorize("@ss.has('system:job:run')")
    @AuditLog(module = "定时任务", action = "立即执行任务", type = OpType.OTHER, bizType = "job", bizId = "#id")
    public R<Void> run(@PathVariable Long id) {
        service.trigger(id);
        return R.ok();
    }
}
