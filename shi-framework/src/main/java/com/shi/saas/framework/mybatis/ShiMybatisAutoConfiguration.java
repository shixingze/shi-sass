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

/**
 * MyBatis-Plus 的自动装配:拦截器链、操作者提供者与公共字段填充。
 *
 * <p>拦截器链的<b>顺序有语义</b>,不能调换:
 * 多租户(先限定到本租户)→ 数据权限(再按角色范围收窄)→ 分页 → 乐观锁 → 防全表更新/删除。
 * 把数据权限放到多租户之前,条件会加在错误的表上;把分页放到过滤之前,总数会算多。
 *
 * <p>两个 Bean 都带 {@code @ConditionalOnMissingBean}:使用者可以在自己的配置里整体替换
 * {@code MybatisPlusInterceptor} 或 {@code MetaObjectHandler},不必关闭自动装配。
 */
@AutoConfiguration
@EnableConfigurationProperties(TenantProperties.class)
public class ShiMybatisAutoConfiguration {

    /** 拦截器链:顺序见类注释,调换会破坏租户/数据权限或分页语义。 */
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
