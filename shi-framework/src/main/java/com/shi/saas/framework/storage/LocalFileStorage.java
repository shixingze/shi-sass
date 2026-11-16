package com.shi.saas.framework.storage;

import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.ShiException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.unit.DataSize;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.stream.Stream;

/**
 * 本地磁盘存储(默认实现)。
 *
 * <p>要点:
 * <ul>
 *   <li><b>原子写</b>:先写同目录下的 {@code .upload-*.part},成功后再 ATOMIC_MOVE 到目标名。
 *       进程崩溃或写满磁盘时不会留下"看起来存在但内容残缺"的文件。</li>
 *   <li><b>边写边算</b>:同时计算 SHA-256 与字节数,超限立刻中止并删除临时文件,
 *       不依赖 multipart 上报的大小(声明大小可以伪造)。</li>
 *   <li><b>路径收敛</b>:key 先过 {@link StorageKeys#requireValid} 的正则,再 normalize 并校验仍在根目录之下,
 *       两道防线共同阻断 {@code ../} 与绝对路径。</li>
 *   <li><b>空目录回收</b>:删除文件后向上清理空目录,避免按租户/月分层后堆积大量空目录。</li>
 * </ul>
 */
@Slf4j
public class LocalFileStorage implements FileStorage {

    private static final int BUFFER_SIZE = 8192;
    private static final String TEMP_PREFIX = ".upload-";
    private static final String TEMP_SUFFIX = ".part";

    private final Path root;
    private final long maxBytes;

    public LocalFileStorage(Path root, DataSize maxFileSize) {
        this.root = root.toAbsolutePath().normalize();
        this.maxBytes = maxFileSize.toBytes();
        try {
            Files.createDirectories(this.root);
        } catch (IOException e) {
            throw new IllegalStateException("无法创建文件存储根目录:" + this.root, e);
        }
        log.info("本地文件存储已启用 root={} maxFileSize={} bytes", this.root, this.maxBytes);
    }

    @Override
    public String type() {
        return "local";
    }

    @Override
    public StoredFile write(String key, InputStream content, long declaredSize, String contentType) {
        if (declaredSize > maxBytes) {
            throw tooLarge();
        }
        Path target = resolve(key);
        Path temp = null;
        try {
            Files.createDirectories(target.getParent());
            temp = Files.createTempFile(target.getParent(), TEMP_PREFIX, TEMP_SUFFIX);
            MessageDigest digest = sha256();
            long written = copy(content, temp, digest);
            move(temp, target);
            temp = null;
            return new StoredFile(key, written, HexFormat.of().formatHex(digest.digest()));
        } catch (IOException e) {
            throw new ShiException(CommonErrorCode.INTERNAL_ERROR, "写入文件失败");
        } finally {
            deleteQuietly(temp);
        }
    }

    @Override
    public InputStream open(String key) {
        Path path = resolve(key);
        // 不跟随符号链接:即使有人在存储目录里放了指向根目录外的链接,也不会被当成文件读出去
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            throw new ShiException(CommonErrorCode.NOT_FOUND, "文件不存在或已被清理");
        }
        try {
            return Files.newInputStream(path);
        } catch (IOException e) {
            throw new ShiException(CommonErrorCode.NOT_FOUND, "文件不存在或已被清理");
        }
    }

    @Override
    public boolean exists(String key) {
        return Files.isRegularFile(resolve(key), LinkOption.NOFOLLOW_LINKS);
    }

    @Override
    public void delete(String key) {
        Path path = resolve(key);
        try {
            Files.deleteIfExists(path);
            pruneEmptyDirectories(path.getParent());
        } catch (IOException e) {
            throw new ShiException(CommonErrorCode.INTERNAL_ERROR, "删除文件失败");
        }
    }

    // ------------------------------------------------------------------ 内部

    private Path resolve(String key) {
        StorageKeys.requireValid(key);
        Path path = root.resolve(key).normalize();
        if (!path.startsWith(root) || path.equals(root)) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "非法的存储键");
        }
        return path;
    }

    /** 逐块搬运并计数:超过上限时抛 413,临时文件由调用方在 finally 清理。 */
    private long copy(InputStream content, Path temp, MessageDigest digest) throws IOException {
        long written = 0;
        byte[] buffer = new byte[BUFFER_SIZE];
        try (DigestInputStream in = new DigestInputStream(content, digest);
             OutputStream out = Files.newOutputStream(temp, StandardOpenOption.WRITE)) {
            int read;
            while ((read = in.read(buffer)) != -1) {
                written += read;
                if (written > maxBytes) {
                    throw tooLarge();
                }
                out.write(buffer, 0, read);
            }
        }
        return written;
    }

    private static void move(Path temp, Path target) throws IOException {
        try {
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            // 少见的文件系统(部分网络卷)不支持原子移动:退化为普通替换,临时文件机制仍然生效
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** 从文件所在目录向上删除空目录,直到根目录(不含)。 */
    private void pruneEmptyDirectories(Path directory) throws IOException {
        Path current = directory;
        while (current != null && current.startsWith(root) && !current.equals(root)) {
            try (Stream<Path> entries = Files.list(current)) {
                if (entries.findAny().isPresent()) {
                    return;
                }
            }
            Files.deleteIfExists(current);
            current = current.getParent();
        }
    }

    private static void deleteQuietly(Path path) {
        if (path == null) {
            return;
        }
        try {
            Files.deleteIfExists(path);
        } catch (IOException e) {
            log.warn("临时文件清理失败:{}", path, e);
        }
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("当前 JVM 不支持 SHA-256", e);
        }
    }

    private ShiException tooLarge() {
        String label = maxBytes >= 1024 * 1024
                ? (maxBytes / 1024 / 1024) + "MB"
                : Math.max(1, maxBytes / 1024) + "KB";
        return new ShiException(CommonErrorCode.PAYLOAD_TOO_LARGE, "文件超过大小上限:" + label);
    }
}
