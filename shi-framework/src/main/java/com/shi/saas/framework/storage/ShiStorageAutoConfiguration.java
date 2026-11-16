package com.shi.saas.framework.storage;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * 文件存储自动配置。默认装配 {@link LocalFileStorage};使用方提供自己的 {@link FileStorage} Bean
 * (对象存储)时本实现自动让位,业务代码无需改动。
 */
@AutoConfiguration
@EnableConfigurationProperties(StorageProperties.class)
public class ShiStorageAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(FileStorage.class)
    @ConditionalOnProperty(prefix = "shi.storage", name = "type", havingValue = "local", matchIfMissing = true)
    public FileStorage localFileStorage(StorageProperties properties) {
        return new LocalFileStorage(properties.getLocal().rootPath(), properties.getMaxFileSize());
    }
}
