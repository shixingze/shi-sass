package com.shi.saas.framework.securitycheck;

import com.shi.saas.framework.dataclass.DataClassAutoConfiguration;
import com.shi.saas.framework.dataclass.DataCipher;
import com.shi.saas.framework.security.SecurityProperties;
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

import java.util.List;

/** 安全体检:框架内置检查项 + 汇集所有 {@link SecurityCheckContributor} 的执行器。 */
@AutoConfiguration(after = DataClassAutoConfiguration.class)
public class SecurityCheckAutoConfiguration {

    @Bean
    public FrameworkSecurityChecks frameworkSecurityChecks(DataCipher cipher,
                                                           @Qualifier("shiCoreFlyway") ObjectProvider<Flyway> coreFlyway) {
        return new FrameworkSecurityChecks(cipher, coreFlyway);
    }

    @Bean
    public SecurityCheckService securityCheckService(List<SecurityCheckContributor> contributors, Environment environment,
                                                     SecurityProperties security) {
        return new SecurityCheckService(contributors, environment, security);
    }
}
