package com.shi.saas.framework.mybatis;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.BlockAttackInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.DataPermissionInterceptor;
import com.shi.saas.framework.datascope.DataScopeProvider;
import com.shi.saas.framework.datascope.ShiDataPermissionHandler;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.shi.saas.framework.tenant.ShiTenantLineHandler;
import com.shi.saas.framework.tenant.TenantProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

import java.util.Optional;

@AutoConfiguration
@EnableConfigurationProperties(TenantProperties.class)
public class ShiMybatisAutoConfiguration {

    /**
     * 插件顺序按 MyBatis-Plus 官方建议:多租户 → 分页 → 乐观锁 → 防全表更新/删除。
     */
    @Bean
    @ConditionalOnMissingBean
    public MybatisPlusInterceptor mybatisPlusInterceptor(TenantProperties tenantProperties,
                                                         ObjectProvider<DataScopeProvider> dataScopeProviders) {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        interceptor.addInnerInterceptor(new TenantLineInnerInterceptor(new ShiTenantLineHandler(tenantProperties)));
        // 数据权限紧跟租户之后:先限定租户,再按角色的数据范围收窄
        interceptor.addInnerInterceptor(new DataPermissionInterceptor(
                new ShiDataPermissionHandler(() -> dataScopeProviders.orderedStream().toList())));
        interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL));
        interceptor.addInnerInterceptor(new OptimisticLockerInnerInterceptor());
        interceptor.addInnerInterceptor(new BlockAttackInnerInterceptor());
        return interceptor;
    }

    @Bean
    @ConditionalOnMissingBean
    public OperatorProvider operatorProvider() {
        return Optional::empty;
    }

    @Bean
    @ConditionalOnMissingBean(MetaObjectHandler.class)
    public MetaObjectHandler shiMetaObjectHandler(OperatorProvider operatorProvider) {
        return new ShiMetaObjectHandler(operatorProvider);
    }
}
