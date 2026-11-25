package com.shi.plugin.demo.plugin;

import com.shi.plugin.demo.mapper.DemoGadgetMapper;
import com.shi.plugin.demo.entity.DemoGadget;
import com.shi.saas.framework.audit.AuditEnrichment;
import com.shi.saas.framework.audit.AuditEnricher;
import org.springframework.stereotype.Component;

/**
 * 给插件业务的审计记录补业务上下文。
 *
 * <p>补充内容写进 {@code sys_audit_log.context}(JSON),不参与检索;不要放敏感字段。
 */
@Component
public class DemoAuditEnricher implements AuditEnricher {

    private final DemoGadgetMapper gadgetMapper;

    public DemoAuditEnricher(DemoGadgetMapper gadgetMapper) {
        this.gadgetMapper = gadgetMapper;
    }

    @Override
    public void enrich(AuditEnrichment target) {
        if (!"plugin-gadget".equals(target.bizType()) || target.bizId() == null) {
            return;
        }
        Long id;
        try {
            id = Long.valueOf(target.bizId());
        } catch (NumberFormatException e) {
            return;
        }
        DemoGadget gadget = gadgetMapper.selectById(id);
        if (gadget != null) {
            target.put("gadgetSpec", gadget.getSpec());
        }
    }
}
