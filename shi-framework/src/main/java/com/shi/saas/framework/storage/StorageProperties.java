package com.shi.saas.framework.storage;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 文件存储配置(shi.storage.*)。
 * <p>默认值就是"能直接用"的本地方案:文件放在 {@code ./data/files},单文件 20MB,只允许常见办公/图片/音视频格式。
 * 生产建议显式设置 {@code shi.storage.local.root} 为独立数据盘或共享卷,并把 {@code spring.servlet.multipart.max-file-size}
 * 调到不小于 {@code max-file-size}(略大一点,让超限由本框架返回统一错误码,而不是容器返回 HTML)。
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "shi.storage")
public class StorageProperties {

    /** 存储类型。当前内置 local;接入对象存储时填自己的类型并提供 FileStorage Bean。 */
    private String type = "local";

    /** 单文件大小上限。写入时逐块计数,超限即中止并清理临时文件。 */
    private DataSize maxFileSize = DataSize.ofMegabytes(20);

    /**
     * 允许上传的扩展名(小写,不含点)。默认不包含 svg / html / js:这些类型会在大类浏览器里执行脚本,
     * 即使下载时强制 attachment,也不值得为此留下 XSS 面。需要时由使用方显式追加。
     */
    private List<String> allowedExtensions = List.of(
            "jpg", "jpeg", "png", "gif", "webp", "bmp",
            "pdf", "txt", "csv", "md",
            "doc", "docx", "xls", "xlsx", "ppt", "pptx",
            "zip", "7z", "rar",
            "mp3", "mp4", "wav");

    private final Local local = new Local();

    /** 允许的扩展名集合(小写、去重、不可变)。 */
    public Set<String> allowedExtensionSet() {
        Set<String> result = new LinkedHashSet<>();
        for (String extension : allowedExtensions) {
            if (extension != null && !extension.isBlank()) {
                result.add(extension.trim().toLowerCase(Locale.ROOT));
            }
        }
        return Set.copyOf(result);
    }

    @Getter
    @Setter
    public static class Local {

        /**
         * 存储根目录。相对路径按进程工作目录解析。
         * 多节点部署时必须指向共享卷(如 NFS / 云盘),否则 A 节点上传的文件 B 节点下载不到。
         */
        private String root = "./data/files";

        public Path rootPath() {
            return Path.of(root).toAbsolutePath().normalize();
        }
    }
}
