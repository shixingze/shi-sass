/**
 * 文件存储:一个 SPI 加一个本地实现。
 *
 * <p>{@code FileStorage} 是唯一对业务暴露的接口,业务不关心文件落在本地磁盘还是对象存储;
 * 本地实现做三件事:<b>魔数校验</b>(不信扩展名)、边写边算 <b>SHA-256</b>、写同目录临时文件后
 * <b>原子改名</b>落盘,并用 {@code .upload-*.part} 标记未完成的写入。{@code FileTypes} 维护允许的类型与 MIME 对应关系。
 * 换存储只需实现接口并把 {@code shi.storage.type} 指向新的实现名。
 *
 * <p>依赖方向:本包<b>不依赖</b>其他 framework 包。
 */
package com.shi.saas.framework.storage;
