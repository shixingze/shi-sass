package com.shi.saas.server;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 运行日志参数(实际生效的是 logback-spring.xml,它在容器启动之前就读取这些配置)。
 * 这里只做一件事:启动时校验取值。Logback 遇到不认识的 format 只会打一条 WARN 然后没有任何日志输出,
 * 校验失败则让应用直接启动失败并说明原因。
 */
@Validated
@ConfigurationProperties("shi.log")
public record ShiLogProperties(
        /* 日志格式:text 便于阅读,json 供容器/日志平台采集 */
        @Pattern(regexp = "text|json", message = "只能是 text 或 json(小写)") String format,
        @NotBlank String dir,
        @Min(1) int maxHistory,
        @NotBlank String maxFileSize,
        @NotBlank String totalSizeCap) {
}
