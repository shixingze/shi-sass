package com.shi.plugin.demo;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.ComponentScan;

/**
 * 插件入口。<b>这是整个插件唯一需要被框架发现的东西</b>:它通过
 * {@code META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports} 注册,
 * 主应用既不用改 {@code @ComponentScan},也不用改 {@code @MapperScan}。
 *
 * <p>三个职责:
 * <ul>
 *   <li>{@code @ComponentScan} 扫插件的 Controller / Service / Convert 与扩展点实现;</li>
 *   <li>{@code @MapperScan} 扫插件的 Mapper(可以存在多个 {@code @MapperScan},与核心互不干扰);</li>
 *   <li>自身作为 {@code @AutoConfiguration} 被 Spring Boot 装配,顺序在核心的自动配置之后。</li>
 * </ul>
 *
 * <p>反面例子:插件里<b>不要</b>放 {@code @SpringBootApplication}。一个进程只能有一个启动类,
 * 插件是"被装配的模块",不是"另一个应用"。
 */
@AutoConfiguration
@ComponentScan(basePackages = {
        "com.shi.plugin.demo.controller",
        "com.shi.plugin.demo.service",
        "com.shi.plugin.demo.convert",
        "com.shi.plugin.demo.plugin"})
@MapperScan("com.shi.plugin.demo.mapper")
public class DemoPluginAutoConfiguration {
}
