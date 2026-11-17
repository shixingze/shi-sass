package com.shi.saas.framework.storage;

import java.io.InputStream;

/**
 * 文件存储 SPI(归档文档 10)。业务代码只依赖这个接口,不关心文件落在本地磁盘还是对象存储:
 * <ul>
 *   <li>默认实现是 {@link LocalFileStorage}(单机/共享卷);接入 S3、OSS、MinIO 时提供自己的 Bean 即可,
 *       框架的实现带 {@code @ConditionalOnMissingBean} 会自动让位。</li>
 *   <li>实现必须是<b>幂等可重试</b>的:同一个 key 重复写入以最后一次为准。</li>
 *   <li>实现不负责元数据与权限:租户隔离、权限点、审计都在业务层(见 {@code FileService})。</li>
 * </ul>
 *
 * <p>key 由 {@link StorageKeys} 生成并校验,形如 {@code tenant/1/2026/10/<uuid>.pdf}。
 * 业务层禁止把用户提供的文件名拼进 key:文件名只存数据库,用于展示与下载时的 Content-Disposition。
 */
public interface FileStorage {

    /** 存储类型,写入 {@code sys_file.storage_type},便于日后多种存储并存时定位文件。 */
    String type();

    /**
     * 写入一个对象。实现必须保证"要么完整写入,要么什么都不留下"(先写临时文件再原子移动),
     * 并且边写边校验大小上限,不能先落盘再检查。
     *
     * @param key          存储键,由 {@link StorageKeys#create} 生成
     * @param content      内容流,由调用方关闭
     * @param declaredSize 声明的大小(字节),未知时传 -1;实际大小以写入的字节数为准
     * @param contentType  内容类型(已经过 {@link FileTypes} 校验),仅用于对象存储的元数据
     * @return 实际写入的大小与内容摘要
     */
    StoredFile write(String key, InputStream content, long declaredSize, String contentType);

    /** 打开一个对象;不存在时抛出 {@code NOT_FOUND}。调用方负责关闭。 */
    InputStream open(String key);

    boolean exists(String key);

    /** 删除对象;不存在视为成功(便于重试与补偿)。 */
    void delete(String key);
}
