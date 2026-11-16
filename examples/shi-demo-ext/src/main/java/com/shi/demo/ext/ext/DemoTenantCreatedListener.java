package com.shi.demo.ext.ext;

import com.shi.saas.module.system.api.event.TenantCreatedEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 领域事件示例:租户开通后做"核心之外"的事(发通知、在外部系统建租户、注册回调)。
 *
 * <p>用 {@code AFTER_COMMIT} 而不是普通 {@code @EventListener}:普通监听器在事务提交前触发,
 * 那时读库还读不到新租户;而且这里抛异常不会回滚已经提交的租户——这正是事件与
 * {@link DemoTenantInitializer}(同事务、失败即回滚)的分工。
 */
@Slf4j
@Component
public class DemoTenantCreatedListener {

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onTenantCreated(TenantCreatedEvent event) {
        log.info("收到租户创建事件 tenant={} code={} admin={}",
                event.tenantId(), event.code(), event.adminUsername());
        // 真实项目:发开通邮件、调外部系统 API。失败请自行重试或落库,不要抛出。
    }
}
