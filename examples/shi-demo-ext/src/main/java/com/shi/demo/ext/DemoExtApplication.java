package com.shi.demo.ext;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 示例扩展项目:包名与核心完全不同(com.shi.demo.ext),只通过 starter 获得核心能力。
 * 业务代码、业务表、业务迁移都在这里,核心升级时本项目只需改依赖版本。
 */
@SpringBootApplication
@MapperScan("com.shi.demo.ext.mapper")
public class DemoExtApplication {

    public static void main(String[] args) {
        SpringApplication.run(DemoExtApplication.class, args);
    }
}
