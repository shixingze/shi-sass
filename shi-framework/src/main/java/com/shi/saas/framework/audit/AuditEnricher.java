package com.shi.saas.framework.audit;

/**
 * 审计上下文扩展点(架构文档 4.3):给审计记录补充业务上下文,例如单据号、审批节点、
 * 外部系统请求 ID、变更前后所属组织等核心不认识的字段。
 *
 * <p>实现方式:声明为 Spring Bean 即生效。
 * <pre>{@code
 * @Component
 * public class ContractAuditEnricher implements AuditEnricher {
 *     @Override
 *     public void enrich(AuditEnrichment target) {
 *         if ("contract".equals(target.bizType()) && target.bizId() != null) {
 *             target.put("contractNo", contractNoOf(target.bizId()));
 *         }
 *     }
 * }
 * }</pre>
 *
 * <p>约定:
 * <ul>
 *   <li>实现必须是只读的查库/取上下文的动作,<b>不得修改业务数据</b>;它跑在业务方法返回之后、同一次调用栈里;</li>
 *   <li>抛出的异常会被吞掉并记 warn 日志,不会影响业务结果,也不会丢审计记录;</li>
 *   <li>补充内容进 {@code sys_audit_log.context}(JSON),<b>不进入检索条件</b>;</li>
 *   <li>不要把敏感字段(密码、手机号明文等)放进来:审计表只追加且长期保留。</li>
 * </ul>
 */
@FunctionalInterface
public interface AuditEnricher {

    /** 向 {@code target} 里 put 需要补充的上下文;没有可补充的就什么都不做。 */
    void enrich(AuditEnrichment target);
}
