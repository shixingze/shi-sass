package com.shi.plugin.workflow;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.ComponentScan;

/**
 * 工作流插件入口。
 *
 * <p>与 {@code shi-plugin-demo} 完全同构:唯一被框架发现的东西是这个 {@code @AutoConfiguration},
 * 它通过 {@code META-INF/spring/...AutoConfiguration.imports} 注册,宿主既不用改 {@code @ComponentScan},
 * 也不用改 {@code @MapperScan}。
 *
 * <p>本插件刻意<b>不依赖</b> Flowable / Camunda:引擎是自研的轻量 token 引擎,只认 {@code contract} 包里的
 * JSON 契约。这样它既能独立演示,也不会把宿主的流程语义绑死在某一个 BPM 产品上。
 */
@AutoConfiguration
@ComponentScan(basePackages = {
        "com.shi.plugin.workflow.api",
        "com.shi.plugin.workflow.contract",
        "com.shi.plugin.workflow.controller",
        "com.shi.plugin.workflow.convert",
        "com.shi.plugin.workflow.demo",
        "com.shi.plugin.workflow.engine",
        "com.shi.plugin.workflow.plugin",
        "com.shi.plugin.workflow.service"})
@MapperScan("com.shi.plugin.workflow.mapper")
public class WorkflowPluginAutoConfiguration {
}
