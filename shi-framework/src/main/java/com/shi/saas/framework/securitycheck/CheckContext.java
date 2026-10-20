package com.shi.saas.framework.securitycheck;

import com.shi.saas.framework.security.SecurityProperties;
import org.springframework.core.env.Environment;

import java.util.Arrays;
import java.util.Set;

/**
 * 检查项能看到的运行环境:有类型的安全配置(含默认值,而不是只看"有没有显式设置")、完整的 Environment、是否生产。
 */
public final class CheckContext {

    /** 这些 profile 视为非生产。没有激活任何 profile 时按生产对待(宁严勿松)。 */
    private static final Set<String> NON_PRODUCTION = Set.of("dev", "test", "local");

    private final Environment environment;
    private final SecurityProperties security;

    public CheckContext(Environment environment, SecurityProperties security) {
        this.environment = environment;
        this.security = security;
    }

    public SecurityProperties security() {
        return security;
    }

    public Environment environment() {
        return environment;
    }

    public String property(String key) {
        return environment.getProperty(key);
    }

    public boolean production() {
        return Arrays.stream(environment.getActiveProfiles()).noneMatch(p -> NON_PRODUCTION.contains(p.toLowerCase()));
    }
}
