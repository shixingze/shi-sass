package com.shi.saas.module.system.dto.file;

import java.io.InputStream;

/**
 * 下载用:元数据 + 内容流。Controller 只依赖 DTO(不接触 Entity),流由 Spring 在写完响应后关闭。
 */
public record FileContent(FileResp file, InputStream content) {
}
