package com.shi.saas.framework.dataclass;

import com.fasterxml.jackson.databind.Module;
import com.fasterxml.jackson.databind.module.SimpleModule;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/** 数据分级:响应脱敏(Jackson 模块)与加密(DataCipher)。 */
@AutoConfiguration
@EnableConfigurationProperties(DataClassProperties.class)
public class DataClassAutoConfiguration {

    @Bean
    public DataCipher dataCipher(DataClassProperties properties) {
        DataCipher cipher = DataCipher.from(properties);
        DataCipherHolder.set(cipher);
        return cipher;
    }

    /** Spring Boot 会把所有 Module Bean 注册到 MVC 使用的 ObjectMapper。 */
    @Bean
    @ConditionalOnClass(Module.class)
    public Module shiDataClassJacksonModule() {
        SimpleModule module = new SimpleModule("shi-data-class");
        module.setSerializerModifier(new DataClassSerializerModifier());
        return module;
    }
}
