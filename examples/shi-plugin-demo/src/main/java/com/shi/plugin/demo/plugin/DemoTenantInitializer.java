package com.shi.plugin.demo.plugin;

import com.shi.plugin.demo.entity.DemoGadget;
import com.shi.plugin.demo.mapper.DemoGadgetMapper;
import com.shi.saas.module.system.api.event.TenantCreatedEvent;
import com.shi.saas.module.system.spi.TenantInitializer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 新租户开通时,给它在插件表里建一条初始数据。
 *
 * <p>语义要点(与核心的约定一致):本方法跑在租户创建事务内,抛异常会让整个租户开通回滚。
 * 如果这段初始化"失败也能接受",请自己 try/catch 并记日志,不要用异常表达"无所谓"。
 */
@Slf4j
@Component
public class DemoTenantInitializer implements TenantInitializer {

    private final DemoGadgetMapper gadgetMapper;

    public DemoTenantInitializer(DemoGadgetMapper gadgetMapper) {
        this.gadgetMapper = gadgetMapper;
    }

    @Override
    public void initialize(TenantCreatedEvent tenant) {
        DemoGadget gadget = new DemoGadget();
        gadget.setName("默认示例");
        gadget.setSpec("由插件在租户开通时创建");
        gadget.setStatus(0);
        gadgetMapper.insert(gadget);
        log.info("插件初始化完成:tenant={} gadget={}", tenant.code(), gadget.getId());
    }
}
