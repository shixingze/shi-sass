package com.shi.saas.framework.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.framework.mybatis.OperatorProvider;
import com.shi.saas.framework.mybatis.ShiMybatisAutoConfiguration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.authentication.logout.CompositeLogoutHandler;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.CompositeSessionAuthenticationStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.csrf.CsrfLogoutHandler;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.session.web.http.DefaultCookieSerializer;

import java.util.List;

/**
 * 认证与会话基础设施(架构文档第 6 节):
 * 服务端会话 + httpOnly Cookie、CSRF、统一 JSON 错误、登录后防会话固定、并发会话上限、安全响应头。
 */
@AutoConfiguration(before = {ShiMybatisAutoConfiguration.class, SecurityAutoConfiguration.class,
        UserDetailsServiceAutoConfiguration.class})
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableConfigurationProperties(SecurityProperties.class)
@EnableMethodSecurity
public class ShiSecurityAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public PasswordEncoder passwordEncoder() {
        // 带算法前缀的 DelegatingPasswordEncoder:以后切换默认算法(如 Argon2id),旧哈希仍可校验并可在登录时升级
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    /**
     * 阻止 Spring Boot 自动生成"user + 随机密码"的默认账号:登录完全由本项目的登录接口负责。
     */
    @Bean
    @ConditionalOnMissingBean
    public UserDetailsService noDefaultUserDetailsService() {
        return username -> {
            throw new UsernameNotFoundException("未启用基于 UserDetailsService 的登录");
        };
    }

    @Bean
    @ConditionalOnMissingBean
    public OperatorProvider securityOperatorProvider() {
        return CurrentUser::userId;
    }

    @Bean
    @ConditionalOnMissingBean
    public AuthorizationLoader emptyAuthorizationLoader() {
        return (tenantId, userId) -> AuthorizationLoader.Snapshot.EMPTY;
    }

    @Bean("ss")
    @ConditionalOnMissingBean(name = "ss")
    public ShiPermissionService shiPermissionService() {
        return new ShiPermissionService();
    }

    @Bean
    public SecurityResponses securityResponses(ObjectMapper objectMapper) {
        return new SecurityResponses(objectMapper);
    }

    @Bean
    public DefaultCookieSerializer cookieSerializer(SecurityProperties properties) {
        SecurityProperties.Session session = properties.getSession();
        DefaultCookieSerializer serializer = new DefaultCookieSerializer();
        serializer.setCookieName(session.getCookieName());
        serializer.setUseHttpOnlyCookie(true);
        serializer.setUseSecureCookie(session.isCookieSecure());
        serializer.setSameSite(session.getSameSite());
        serializer.setCookiePath("/");
        return serializer;
    }

    @Bean
    public CsrfTokenRepository csrfTokenRepository(SecurityProperties properties) {
        CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repository.setCookiePath("/");
        repository.setCookieCustomizer(cookie -> cookie
                .secure(properties.getSession().isCookieSecure())
                .sameSite(properties.getSession().getSameSite()));
        return repository;
    }

    @Bean
    public LoginRateLimiter loginRateLimiter(StringRedisTemplate redis, SecurityProperties properties) {
        return new LoginRateLimiter(redis, properties.getRedisKeyPrefix() + "rl:");
    }

    @Bean
    public PermissionVersionService permissionVersionService(StringRedisTemplate redis, SecurityProperties properties) {
        return new PermissionVersionService(redis, properties.getRedisKeyPrefix());
    }

    @Bean
    public SessionLoginSupport sessionLoginSupport(CsrfTokenRepository csrfTokenRepository,
                                                   ObjectProvider<FindByIndexNameSessionRepository<? extends Session>> sessions,
                                                   SecurityProperties properties) {
        FindByIndexNameSessionRepository<? extends Session> repository = sessions.getIfAvailable();
        if (repository == null) {
            throw new IllegalStateException("缺少可按用户名索引的会话仓库:请确认 Redis 可用,"
                    + "并设置 spring.session.redis.repository-type=indexed(starter 默认已设置)");
        }
        // CSRF 令牌的轮换由 SessionLoginSupport 显式完成(见其注释),这里只负责换 Session ID
        SessionAuthenticationStrategy strategy = new CompositeSessionAuthenticationStrategy(
                List.of(new ChangeSessionIdAuthenticationStrategy()));
        LogoutHandler logout = new CompositeLogoutHandler(
                new CsrfLogoutHandler(csrfTokenRepository), new SecurityContextLogoutHandler());
        return new SessionLoginSupport(strategy, logout, csrfTokenRepository, repository,
                properties.getSession().getMaxPerUser());
    }

    @Bean
    public SecurityFilterChain shiSecurityFilterChain(HttpSecurity http,
                                                      CsrfTokenRepository csrfTokenRepository,
                                                      SecurityResponses responses,
                                                      SecurityProperties properties,
                                                      PermissionVersionService permissionVersions,
                                                      SessionLoginSupport sessionLoginSupport,
                                                      AuthorizationLoader authorizationLoader,
                                                      ObjectProvider<PrincipalRefresher> principalRefresher) throws Exception {
        // 系统模块会提供带账号状态检查的实现;没有时退回到只刷新权限
        PrincipalRefresher refresher = principalRefresher.getIfAvailable(() -> current -> {
            AuthorizationLoader.Snapshot snapshot = authorizationLoader.load(current.tenantId(), current.userId());
            return java.util.Optional.of(current.withAuthorization(snapshot.permissions(), snapshot.dataScope()));
        });
        http
                .csrf(csrf -> csrf
                        .csrfTokenRepository(csrfTokenRepository)
                        .csrfTokenRequestHandler(new SpaCsrfTokenRequestHandler()))
                .addFilterAfter(new CsrfCookieFilter(), BasicAuthenticationFilter.class)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(cache -> cache.disable())
                .anonymous(Customizer.withDefaults())
                .headers(headers -> headers
                        .contentSecurityPolicy(csp -> csp.policyDirectives(properties.getContentSecurityPolicy()))
                        .referrerPolicy(ref -> ref.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                        .permissionsPolicyHeader(p -> p.policy("geolocation=(), microphone=(), camera=()"))
                        .frameOptions(frame -> frame.deny())
                        .httpStrictTransportSecurity(hsts -> hsts.includeSubDomains(true).maxAgeInSeconds(31_536_000)))
                .authorizeHttpRequests(auth -> {
                    auth.requestMatchers(HttpMethod.POST, "/api/v1/auth/login").permitAll();
                    auth.requestMatchers(HttpMethod.GET, "/api/v1/auth/csrf").permitAll();
                    // 登录页的租户下拉:未登录可访问,只返回启用租户的「编码 + 名称」
                    auth.requestMatchers(HttpMethod.GET, "/api/v1/auth/tenants").permitAll();
                    auth.requestMatchers("/actuator/health", "/actuator/health/**").permitAll();
                    if (properties.isPermitApiDocs()) {
                        auth.requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll();
                    }
                    auth.requestMatchers("/actuator/**", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").denyAll();
                    auth.requestMatchers("/api/**").authenticated();
                    auth.anyRequest().permitAll();   // 非 API 路径(将来的前端静态资源)
                })
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((request, response, e) ->
                                responses.write(response, 401, CommonErrorCode.UNAUTHORIZED))
                        .accessDeniedHandler((request, response, e) -> {
                            if (e instanceof CsrfException) {
                                responses.write(response, 403, CommonErrorCode.CSRF_INVALID);
                            } else {
                                responses.write(response, 403, CommonErrorCode.FORBIDDEN);
                            }
                        }))
                .addFilterAfter(new TenantContextFilter(), AnonymousAuthenticationFilter.class)
                .addFilterAfter(new PermissionVersionFilter(permissionVersions, refresher, sessionLoginSupport, responses),
                        TenantContextFilter.class)
                .addFilterAfter(new PasswordChangeRequiredFilter(responses), PermissionVersionFilter.class);
        return http.build();
    }
}
