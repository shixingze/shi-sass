package com.shi.saas.framework.audit;

/**
 * 审计记录的落地方。系统模块提供写入数据库的实现;使用者可以追加自己的实现(例如同步到外部不可变存储),
 * 所有 Bean 都会被调用。实现抛出的异常只会被记录,不会影响业务。
 */
public interface AuditSink {

    void write(AuditEntry entry);
}
