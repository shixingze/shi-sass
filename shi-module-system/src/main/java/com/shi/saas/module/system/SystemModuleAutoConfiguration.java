package com.shi.saas.module.system;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.ComponentScan;

/** 系统模块自动配置:使用者项目引入 starter 即可获得本模块的 Bean 与 Mapper。 */
@AutoConfiguration
@ComponentScan(basePackages = {
        "com.shi.saas.module.system.controller",
        "com.shi.saas.module.system.service",
        // 规则类组件(防越权授权、密码策略、平台租户校验)
        "com.shi.saas.module.system.policy",
        // 需要查库的体检项
        "com.shi.saas.module.system.securitycheck",
        // 定时任务处理器(JobHandler):放在这个包下的 @Component 会自动出现在任务管理的处理器下拉框里
        "com.shi.saas.module.system.jobs",
        // MapStruct 生成的实现类(@Component)在 convert 包里
        "com.shi.saas.module.system.convert"})
@MapperScan("com.shi.saas.module.system.mapper")
public class SystemModuleAutoConfiguration {
}
