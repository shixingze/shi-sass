package com.shi.plugin.demo.testapp;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 测试用的"宿主应用":一个只做装配、不含任何插件包扫描的最小启动类。
 *
 * <p>故意放在 {@code com.shi.plugin.demo.testapp} 而不是 {@code com.shi.plugin.demo}:
 * 这样它的 {@code @SpringBootApplication} 扫不到插件的 Controller / Service / Mapper。
 * 如果测试能通过,就说明<b>插件的 Bean 完全靠自己的自动配置装配成功</b>,
 * 而不是被宿主应用的包扫描"顺手带进来"的。
 *
 * <p>这与生产形态一致:真实的宿主是 {@code shi-server},它也只会扫自己的包。
 */
@SpringBootApplication
public class PluginTestApplication {

    public static void main(String[] args) {
        SpringApplication.run(PluginTestApplication.class, args);
    }
}
