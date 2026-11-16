package com.shi.demo.ext.ext;

import com.shi.saas.framework.audit.AuditEnrichment;
import com.shi.saas.framework.audit.AuditEnricher;
import org.springframework.stereotype.Component;

/**
 * 扩展点示例:给业务对象的审计记录补充上下文。
 *
 * <p>核心不认识"备注"这类业务概念,但审计页面需要它。这里给 {@code bizType=demo_note}
 * 的记录补一个来源标记,演示 AuditEnricher 的用法;真实项目里常见的是补单据号、项目名、审批节点。
 */
@Component
public class DemoAuditEnricher implements AuditEnricher {

    @Override
    public void enrich(AuditEnrichment target) {
        if ("demo_note".equals(target.bizType())) {
            target.put("来源", "demo-ext").put("bizId", target.bizId());
        }
    }
}
