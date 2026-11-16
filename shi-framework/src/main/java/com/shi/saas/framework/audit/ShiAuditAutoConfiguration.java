package com.shi.saas.framework.audit;

import org.springframework.aop.Advisor;
import org.springframework.aop.support.DefaultPointcutAdvisor;
import org.springframework.aop.support.annotation.AnnotationMatchingPointcut;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Role;

/** 注册 {@link AuditLog} 拦截器。顺序 100:在方法级鉴权(@PreAuthorize)之外,使被拒绝的调用也留痕。 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class ShiAuditAutoConfiguration {

    /** 基础设施 Bean:必须是 static + ROLE_INFRASTRUCTURE,自动代理创建器才会把它当作切面。 */
    @Bean
    @Role(BeanDefinition.ROLE_INFRASTRUCTURE)
    public static Advisor shiAuditAdvisor(ObjectProvider<AuditSink> sinks,
                                          ObjectProvider<AuditEnricher> enrichers) {
        DefaultPointcutAdvisor advisor = new DefaultPointcutAdvisor(
                AnnotationMatchingPointcut.forMethodAnnotation(AuditLog.class),
                new AuditInterceptor(sinks, enrichers));
        advisor.setOrder(100);
        return advisor;
    }
}
