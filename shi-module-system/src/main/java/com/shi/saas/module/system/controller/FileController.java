package com.shi.saas.module.system.controller;

import com.shi.saas.common.api.PageResult;
import com.shi.saas.common.api.R;
import com.shi.saas.framework.audit.AuditLog;
import com.shi.saas.framework.audit.OpType;
import com.shi.saas.framework.storage.FileTypes;
import com.shi.saas.module.system.dto.file.FileContent;
import com.shi.saas.module.system.dto.file.FileQuery;
import com.shi.saas.module.system.dto.file.FileResp;
import com.shi.saas.module.system.dto.file.FileUpdateReq;
import com.shi.saas.module.system.service.FileService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;

/**
 * 文件管理(租户内)。
 *
 * <p>下载走接口而不是静态目录:每个请求都要过权限点与租户过滤,响应头强制 {@code attachment}
 * (图片/PDF 可用 {@code ?inline=true} 在页面内预览),并禁止缓存,避免共享终端上留下可见副本。
 */
@Validated
@RestController
@RequestMapping("/api/v1/system/files")
public class FileController {

    private final FileService service;

    public FileController(FileService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("@ss.has('system:file:list')")
    public R<PageResult<FileResp>> page(@Valid @ModelAttribute FileQuery query) {
        return R.ok(service.page(query));
    }

    @GetMapping("/{id}")
    @PreAuthorize("@ss.has('system:file:list')")
    public R<FileResp> get(@PathVariable Long id) {
        return R.ok(service.get(id));
    }

    /**
     * 下载 / 预览。inline=true 只对图片与 PDF 生效(其余类型仍然强制下载)。
     */
    @GetMapping("/{id}/content")
    @PreAuthorize("@ss.has('system:file:download')")
    public ResponseEntity<Resource> content(@PathVariable Long id,
                                            @RequestParam(defaultValue = "false") boolean inline) {
        FileContent content = service.open(id);
        FileResp meta = content.file();
        MediaType mediaType = MediaType.parseMediaType(meta.contentType());
        boolean preview = inline && FileTypes.inlineSafe(meta.contentType());
        ContentDisposition disposition = (preview ? ContentDisposition.inline() : ContentDisposition.attachment())
                .filename(meta.name(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .contentType(mediaType)
                .contentLength(meta.sizeBytes())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .cacheControl(CacheControl.noStore().cachePrivate())
                .header("X-Content-Type-Options", "nosniff")
                .body(new InputStreamResource(content.content()));
    }

    /** 上传。bizType / bizId 用于把附件挂到业务对象上(例如 avatar、合同编号)。 */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("@ss.has('system:file:upload')")
    @AuditLog(module = "文件管理", action = "上传文件", type = OpType.ADD, bizType = "file", bizId = "#result?.data?.id")
    public R<FileResp> upload(@RequestPart("file") MultipartFile file,
                              @RequestParam(required = false) @Size(max = 64) String bizType,
                              @RequestParam(required = false) @Size(max = 64) String bizId,
                              @RequestParam(required = false) @Size(max = 255) String remark) {
        return R.ok(service.upload(file, bizType, bizId, remark));
    }

    /** 修改展示名与备注(扩展名不可改)。 */
    @PutMapping("/{id}")
    @PreAuthorize("@ss.has('system:file:update')")
    @AuditLog(module = "文件管理", action = "修改文件信息", type = OpType.UPDATE, bizType = "file", bizId = "#id")
    public R<FileResp> update(@PathVariable Long id, @Valid @RequestBody FileUpdateReq req) {
        return R.ok(service.update(id, req));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("@ss.has('system:file:delete')")
    @AuditLog(module = "文件管理", action = "删除文件", type = OpType.DELETE, bizType = "file", bizId = "#id")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok();
    }
}
