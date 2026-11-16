package com.shi.saas.module.system.controller;

import com.shi.saas.framework.audit.AuditLog;
import com.shi.saas.framework.audit.OpType;
import com.shi.saas.common.api.PageResult;
import com.shi.saas.common.api.R;
import com.shi.saas.module.system.dto.dict.DictDataCreateReq;
import com.shi.saas.module.system.dto.dict.DictDataResp;
import com.shi.saas.module.system.dto.dict.DictDataUpdateReq;
import com.shi.saas.module.system.dto.dict.DictOptionResp;
import com.shi.saas.module.system.dto.dict.DictTypeCreateReq;
import com.shi.saas.module.system.dto.dict.DictTypeQuery;
import com.shi.saas.module.system.dto.dict.DictTypeResp;
import com.shi.saas.module.system.dto.dict.DictTypeUpdateReq;
import com.shi.saas.module.system.service.DictService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 字典(全局数据:所有租户可读,只有平台租户可改)。 */
@Validated
@RestController
@RequestMapping("/api/v1/system")
public class DictController {

    private final DictService service;

    public DictController(DictService service) {
        this.service = service;
    }

    @GetMapping("/dict-types")
    @PreAuthorize("@ss.has('system:dict:list')")
    public R<PageResult<DictTypeResp>> pageTypes(@Valid @ModelAttribute DictTypeQuery query) {
        return R.ok(service.pageTypes(query));
    }

    @PostMapping("/dict-types")
    @PreAuthorize("@ss.has('system:dict:create')")
    @AuditLog(module = "字典管理", action = "新增字典类型", type = OpType.ADD, bizType = "dict-type", bizId = "#result?.data?.id")
    public R<DictTypeResp> createType(@Valid @RequestBody DictTypeCreateReq req) {
        return R.ok(service.createType(req));
    }

    @PutMapping("/dict-types/{id}")
    @PreAuthorize("@ss.has('system:dict:update')")
    @AuditLog(module = "字典管理", action = "修改字典类型", type = OpType.UPDATE, bizType = "dict-type", bizId = "#id")
    public R<DictTypeResp> updateType(@PathVariable Long id, @Valid @RequestBody DictTypeUpdateReq req) {
        return R.ok(service.updateType(id, req));
    }

    @DeleteMapping("/dict-types/{id}")
    @PreAuthorize("@ss.has('system:dict:delete')")
    @AuditLog(module = "字典管理", action = "删除字典类型", type = OpType.DELETE, bizType = "dict-type", bizId = "#id")
    public R<Void> deleteType(@PathVariable Long id) {
        service.deleteType(id);
        return R.ok();
    }

    @GetMapping("/dict-data")
    @PreAuthorize("@ss.has('system:dict:list')")
    public R<List<DictDataResp>> listData(@RequestParam @NotBlank String dictType) {
        return R.ok(service.listData(dictType));
    }

    @GetMapping("/dict-data/options")
    @PreAuthorize("@ss.has('system:dict:list')")
    public R<List<DictOptionResp>> options(@RequestParam @NotBlank String dictType) {
        return R.ok(service.options(dictType));
    }

    @PostMapping("/dict-data")
    @PreAuthorize("@ss.has('system:dict:create')")
    @AuditLog(module = "字典管理", action = "新增字典数据", type = OpType.ADD, bizType = "dict-data", bizId = "#result?.data?.id")
    public R<DictDataResp> createData(@Valid @RequestBody DictDataCreateReq req) {
        return R.ok(service.createData(req));
    }

    @PutMapping("/dict-data/{id}")
    @PreAuthorize("@ss.has('system:dict:update')")
    @AuditLog(module = "字典管理", action = "修改字典数据", type = OpType.UPDATE, bizType = "dict-data", bizId = "#id")
    public R<DictDataResp> updateData(@PathVariable Long id, @Valid @RequestBody DictDataUpdateReq req) {
        return R.ok(service.updateData(id, req));
    }

    @DeleteMapping("/dict-data/{id}")
    @PreAuthorize("@ss.has('system:dict:delete')")
    @AuditLog(module = "字典管理", action = "删除字典数据", type = OpType.DELETE, bizType = "dict-data", bizId = "#id")
    public R<Void> deleteData(@PathVariable Long id) {
        service.deleteData(id);
        return R.ok();
    }
}
