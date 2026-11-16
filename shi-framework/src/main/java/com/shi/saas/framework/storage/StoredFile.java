package com.shi.saas.framework.storage;

/**
 * 一次写入的结果。
 *
 * @param key    存储键
 * @param size   实际写入的字节数(不是声明大小)
 * @param sha256 内容摘要(小写十六进制),用于完整性校验与排查"文件被替换"
 */
public record StoredFile(String key, long size, String sha256) {
}
