package com.shi.saas.server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * 官方发行版入口。注意:只扫描本包,核心模块(framework、module-system)通过 starter 的
 * 自动配置接入——这与使用者的扩展项目完全一致,是"依赖而非 fork"的实际验证。
 */
@SpringBootApplication
@EnableConfigurationProperties(ShiLogProperties.class)
public class ShiServerApplication {

    public static void main(String[] args) {
        SpringApplication.run(ShiServerApplication.class, args);
    }
}
