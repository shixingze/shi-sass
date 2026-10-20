package com.shi.saas.framework.tx;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 事务提交之后再执行副作用(写 Redis、踢会话)。
 * <p>必须这样做:如果在提交前就让其他请求"看到变化",它们会读到还没提交的旧数据并把旧结果当成新版本缓存下来,
 * 之后永远不会再重载(权限版本号机制的典型陷阱)。事务回滚则不执行。没有事务时立即执行。
 */
public final class AfterCommit {

    private AfterCommit() {
    }

    public static void run(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }
}
