package com.shi.saas.module.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.PageResult;
import com.shi.saas.common.api.ShiException;
import com.shi.saas.common.util.Like;
import com.shi.saas.framework.audit.AuditContext;
import com.shi.saas.framework.audit.AuditDiff;
import com.shi.saas.framework.storage.FileStorage;
import com.shi.saas.framework.storage.FileTypes;
import com.shi.saas.framework.storage.StorageKeys;
import com.shi.saas.framework.storage.StorageProperties;
import com.shi.saas.framework.storage.StoredFile;
import com.shi.saas.framework.tenant.TenantContext;
import com.shi.saas.framework.tx.AfterCommit;
import com.shi.saas.module.system.convert.FileConvert;
import com.shi.saas.module.system.dto.file.FileContent;
import com.shi.saas.module.system.dto.file.FileQuery;
import com.shi.saas.module.system.dto.file.FileResp;
import com.shi.saas.module.system.dto.file.FileUpdateReq;
import com.shi.saas.module.system.entity.SysFile;
import com.shi.saas.module.system.mapper.SysFileMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.regex.Pattern;

/**
 * 文件管理(租户内)。
 *
 * <p>一次上传的完整链路:
 * <ol>
 *   <li>文件名只做展示用清洗(去路径、去控制字符、限长),扩展名进白名单;</li>
 *   <li>读文件头做魔数校验,由服务端判定 Content-Type;</li>
 *   <li>{@link FileStorage} 生成含租户与时间的存储键,原子写入并计算 SHA-256;</li>
 *   <li>元数据落 {@code sys_file}(租户列由 MyBatis-Plus 强制填充),同时写入字段级审计。</li>
 * </ol>
 *
 * <p>删除是"元数据软删 + 事务提交后物理删除":事务回滚时文件还在,提交后即使物理删除失败也只是留下孤儿文件,
 * 不会出现"库里没了但仍在下载"的状态。
 */
@Slf4j
@Service
public class FileService {

    private static final int MAX_NAME_LENGTH = 255;
    private static final String DEFAULT_NAME = "未命名文件";
    /** 文件名里的路径分隔符与在 Windows 上非法的字符:这些字符对展示没有价值,只会带来歧义。 */
    private static final Pattern ILLEGAL_NAME_CHARS = Pattern.compile("[\\p{Cntrl}\"<>|:*?\\\\/]");

    private final SysFileMapper fileMapper;
    private final FileConvert convert;
    private final FileStorage storage;
    private final StorageProperties properties;

    public FileService(SysFileMapper fileMapper, FileConvert convert, FileStorage storage,
                       StorageProperties properties) {
        this.fileMapper = fileMapper;
        this.convert = convert;
        this.storage = storage;
        this.properties = properties;
    }

    // ------------------------------------------------------------------ 上传

    /** 文件管理入口:写入之后补一条针对文件本身的审计。 */
    @Transactional
    public FileResp upload(MultipartFile part, String bizType, String bizId, String remark) {
        SysFile file = persist(part, bizType, bizId, remark);
        AuditContext.bizId(file.getId());
        AuditContext.changes(AuditDiff.of(null, file));
        return convert.toResp(file);
    }

    /**
     * 供其他业务(头像等)复用:只写入元数据与内容,不碰 {@link AuditContext}。
     * 审计应由调用方按自己的业务对象记录,否则会把文件行与业务对象混进同一条审计。
     */
    @Transactional
    public FileResp store(MultipartFile part, String bizType, String bizId, String remark) {
        return convert.toResp(persist(part, bizType, bizId, remark));
    }

    private SysFile persist(MultipartFile part, String bizType, String bizId, String remark) {
        if (part == null || part.isEmpty()) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "请选择要上传的文件");
        }
        long tenantId = TenantContext.require();
        String name = displayName(part.getOriginalFilename());
        String extension = FileTypes.extensionOf(name)
                .orElseThrow(() -> new ShiException(CommonErrorCode.UNSUPPORTED_MEDIA_TYPE, "文件缺少可识别的扩展名"));
        if (!properties.allowedExtensionSet().contains(extension)) {
            throw new ShiException(CommonErrorCode.UNSUPPORTED_MEDIA_TYPE, "不允许上传 ." + extension + " 文件");
        }

        String contentType;
        StoredFile stored = null;
        try (InputStream raw = part.getInputStream()) {
            // 魔数校验需要回读文件头:BufferedInputStream 的 mark/reset 让"校验"和"写入"共用同一个流
            BufferedInputStream in = new BufferedInputStream(raw);
            contentType = FileTypes.requireConsistent(extension, FileTypes.head(in));
            stored = storage.write(StorageKeys.create(tenantId, extension), in, part.getSize(), contentType);
        } catch (IOException e) {
            // 极端情况下内容已写完、关闭流时才失败:此时还没有元数据,同样要回收
            if (stored != null) {
                deleteQuietly(stored.key());
            }
            throw new ShiException(CommonErrorCode.INTERNAL_ERROR, "读取上传文件失败");
        }

        SysFile file = new SysFile();
        file.setName(name);
        file.setExtension(extension);
        file.setContentType(contentType);
        file.setSizeBytes(stored.size());
        file.setSha256(stored.sha256());
        file.setStorageType(storage.type());
        file.setStorageKey(stored.key());
        file.setBizType(trimToNull(bizType));
        file.setBizId(trimToNull(bizId));
        file.setRemark(trimToNull(remark));
        try {
            fileMapper.insert(file);
        } catch (RuntimeException e) {
            // 元数据没写进去,内容就是孤儿:立刻回收,避免磁盘只增不减
            deleteQuietly(stored.key());
            throw e;
        }
        return file;
    }

    /**
     * 同一事务内的失败回收:内容立即删除,不经过逻辑删除,也不等到提交
     * (调用方随后会抛异常让元数据行一起回滚)。
     */
    public void discardNow(long id) {
        SysFile file = fileMapper.selectById(id);
        if (file == null) {
            return;
        }
        try {
            storage.delete(file.getStorageKey());
        } catch (RuntimeException e) {
            log.warn("回收文件内容失败 id={} key={}", id, file.getStorageKey(), e);
        }
    }

    // ------------------------------------------------------------------ 查询 / 下载

    public PageResult<FileResp> page(FileQuery query) {
        String keyword = Like.escape(query.keyword());
        String bizType = trimToNull(query.bizType());
        String bizId = trimToNull(query.bizId());
        Page<SysFile> page = fileMapper.selectPage(Page.of(query.page(), query.size()),
                new LambdaQueryWrapper<SysFile>()
                        .like(keyword != null, SysFile::getName, keyword)
                        .eq(bizType != null, SysFile::getBizType, bizType)
                        .eq(bizId != null, SysFile::getBizId, bizId)
                        .orderByDesc(SysFile::getCreatedAt)
                        .orderByDesc(SysFile::getId));
        return new PageResult<>(page.getRecords().stream().map(convert::toResp).toList(),
                page.getTotal(), page.getCurrent(), page.getSize());
    }

    public FileResp get(Long id) {
        return convert.toResp(require(id));
    }

    /** 打开内容流。除了数据库的租户过滤,再校验存储键的租户前缀,防止脏数据导致跨租户读取。 */
    public FileContent open(Long id) {
        SysFile file = require(id);
        if (!StorageKeys.belongsTo(file.getStorageKey(), TenantContext.require())) {
            throw new ShiException(CommonErrorCode.FORBIDDEN, "文件不属于当前租户");
        }
        return new FileContent(convert.toResp(file), storage.open(file.getStorageKey()));
    }

    // ------------------------------------------------------------------ 修改 / 删除

    @Transactional
    public FileResp update(Long id, FileUpdateReq req) {
        SysFile current = require(id);
        String name = displayName(req.name());
        String extension = FileTypes.extensionOf(name)
                .orElseThrow(() -> new ShiException(CommonErrorCode.BAD_REQUEST, "文件名需要保留扩展名"));
        if (!extension.equals(current.getExtension())) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "不能修改扩展名:内容类型由文件内容决定");
        }

        SysFile patch = new SysFile();
        patch.setId(id);
        patch.setVersion(current.getVersion());
        patch.setName(name);
        if (req.remark() != null) {
            patch.setRemark(req.remark().trim());
        }
        if (fileMapper.updateById(patch) == 0) {
            throw new ShiException(CommonErrorCode.CONFLICT);
        }
        SysFile after = require(id);
        AuditContext.changes(AuditDiff.of(current, after));
        return convert.toResp(after);
    }

    @Transactional
    public void delete(Long id) {
        SysFile file = require(id);
        fileMapper.deleteById(id);
        AuditContext.changes(AuditDiff.of(file, null));
        String key = file.getStorageKey();
        AfterCommit.run(() -> {
            try {
                storage.delete(key);
            } catch (RuntimeException e) {
                // 元数据已删,物理文件留成孤儿:记录 key 便于运维清理,不影响接口成功
                log.warn("物理文件删除失败,元数据已删除 key={}", key, e);
            }
        });
    }

    // ------------------------------------------------------------------ 内部

    private SysFile require(Long id) {
        SysFile file = fileMapper.selectById(id);
        if (file == null) {
            throw new ShiException(CommonErrorCode.NOT_FOUND, "文件不存在或已删除");
        }
        return file;
    }

    /** 展示名清洗:只留最后一段、去掉控制字符与路径符号、限长;不参与存储路径。 */
    private static String displayName(String raw) {
        String name = raw == null ? "" : raw;
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        name = ILLEGAL_NAME_CHARS.matcher(name).replaceAll("").trim();
        if (name.isEmpty()) {
            name = DEFAULT_NAME;
        }
        if (name.length() > MAX_NAME_LENGTH) {
            String suffix = FileTypes.extensionOf(name).map(e -> "." + e).orElse("");
            name = name.substring(0, Math.max(1, MAX_NAME_LENGTH - suffix.length())) + suffix;
        }
        return name;
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private void deleteQuietly(String key) {
        try {
            storage.delete(key);
        } catch (RuntimeException e) {
            log.warn("回收未落库的文件失败 key={}", key, e);
        }
    }
}
