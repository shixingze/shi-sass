package com.shi.saas.framework.job;

import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.provider.redis.spring.RedisLockProvider;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Duration;
import java.time.ZoneId;

/**
 * 定时任务基础设施:
 * <ul>
 *   <li>开启 {@code @Scheduled}(业务代码里零散的定时方法仍可用,多实例互斥请经 {@link JobRunner});</li>
 *   <li>{@link JobRunner}:多实例互斥,锁存在 Redis,键前缀与其他 Redis 键一致;</li>
 *   <li>{@link JobHandlerRegistry}:所有 {@link JobHandler} Bean 的名册;</li>
 *   <li>{@link JobExecutor} / {@link JobScheduler}:按 {@link JobStore} 里的任务定义自动调度并执行。
 *       任务存在哪里由 {@link JobStore} 的实现决定(系统模块提供数据库实现),没有实现时调度器不工作。</li>
 * </ul>
 * 调度线程池大小由 {@code spring.task.scheduling.pool.size} 控制(默认值见 ShiDefaultsEnvironmentPostProcessor)。
 */
@AutoConfiguration(after = RedisAutoConfiguration.class)
@EnableScheduling
public class ShiJobAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(LockProvider.class)
    public LockProvider shiJobLockProvider(RedisConnectionFactory connectionFactory,
                                           @Value("${shi.security.redis-key-prefix:shi:}") String redisKeyPrefix) {
        return new RedisLockProvider(connectionFactory, "default", redisKeyPrefix + "job-lock");
    }

    @Bean
    @ConditionalOnMissingBean
    public JobRunner jobRunner(LockProvider lockProvider) {
        return new JobRunner(lockProvider);
    }

    @Bean
    @ConditionalOnMissingBean
    public JobHandlerRegistry jobHandlerRegistry(ObjectProvider<JobHandler> handlers) {
        return new JobHandlerRegistry(handlers.orderedStream().toList());
    }

    @Bean
    @ConditionalOnMissingBean
    public JobExecutor jobExecutor(JobRunner runner, JobHandlerRegistry handlers, ObjectProvider<JobStore> store) {
        return new JobExecutor(runner, handlers, store.getIfAvailable());
    }

    @Bean(destroyMethod = "stop")
    @ConditionalOnMissingBean
    public JobScheduler jobScheduler(TaskScheduler taskScheduler, ObjectProvider<JobStore> store, JobExecutor executor,
                                     @Value("${shi.job.scheduler.enabled:true}") boolean enabled,
                                     @Value("${shi.job.timezone:UTC}") String timezone,
                                     @Value("${shi.job.scheduler.sync-interval:PT30S}") Duration syncInterval) {
        return new JobScheduler(taskScheduler, store.getIfAvailable(), executor, enabled, ZoneId.of(timezone), syncInterval);
    }

    /** 应用完全启动后再开始调度,避免任务在 Bean 还没装配完时就触发。 */
    @Bean
    public ApplicationListener<ApplicationReadyEvent> jobSchedulerStarter(JobScheduler scheduler) {
        return event -> scheduler.start();
    }
}
