package com.shi.saas.framework.storage;

import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.ShiException;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 存储键规范:由系统生成、可校验,永不含用户输入。
 *
 * <pre>
 * tenant/&lt;租户ID&gt;/&lt;年&gt;/&lt;月&gt;/&lt;32 位 uuid&gt;.&lt;扩展名&gt;
 * tenant/12/2026/10/6f1c0f9e2b7d4c1e8a3f5b9d0c2e4a68.pdf
 * </pre>
 *
 * 这样分层的理由:按租户/月份切分目录,单目录文件数可控,备份与按租户导出都好做;
 * 文件名不参与路径,中文名、超长名、{@code ../} 都不会影响落盘位置。
 */
public final class StorageKeys {

    /** 只允许系统生成的形状:任何外部传入的 key(例如库里的脏数据)都必须先过这一关。 */
    private static final Pattern VALID = Pattern.compile(
            "tenant/\\d{1,19}/\\d{4}/\\d{2}/[0-9a-f]{32}(\\.[a-z0-9]{1,16})?");

    private StorageKeys() {
    }

    /**
     * 生成新键。
     *
     * @param extension 小写扩展名(不含点),由 {@link FileTypes#extensionOf} 得到
     */
    public static String create(long tenantId, String extension) {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        String name = UUID.randomUUID().toString().replace("-", "");
        String suffix = extension == null || extension.isBlank() ? "" : "." + extension.toLowerCase(Locale.ROOT);
        return "tenant/" + tenantId + "/" + today.getYear() + "/" + String.format("%02d", today.getMonthValue())
                + "/" + name + suffix;
    }

    /** 校验形状;不合法直接 400。返回原值便于链式使用。 */
    public static String requireValid(String key) {
        if (key == null || !VALID.matcher(key).matches()) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "非法的存储键");
        }
        return key;
    }

    /** 键是否属于某个租户(防线之二:即使数据库里出现跨租户的行,也不会读到别人的文件)。 */
    public static boolean belongsTo(String key, long tenantId) {
        return key != null && key.startsWith("tenant/" + tenantId + "/");
    }
}
