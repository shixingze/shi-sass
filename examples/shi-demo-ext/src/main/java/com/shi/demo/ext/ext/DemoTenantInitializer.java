package com.shi.demo.ext.ext;

import com.shi.demo.ext.entity.DemoNote;
import com.shi.demo.ext.mapper.DemoNoteMapper;
import com.shi.saas.module.system.api.event.TenantCreatedEvent;
import com.shi.saas.module.system.spi.TenantInitializer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 扩展点示例:新租户开通时自动建一条示例数据。
 *
 * <p>真实项目里这一段通常是"默认仓库""默认审批流程""示例项目"之类的初始化。
 * 注意它跑在核心的租户事务里:这里抛异常会让整个租户创建回滚(见 TenantInitializer 的约定)。
 */
@Slf4j
@Component
public class DemoTenantInitializer implements TenantInitializer {

    private final DemoNoteMapper noteMapper;

    public DemoTenantInitializer(DemoNoteMapper noteMapper) {
        this.noteMapper = noteMapper;
    }

    @Override
    public void initialize(TenantCreatedEvent tenant) {
        DemoNote note = new DemoNote();
        note.setTitle("welcome-" + tenant.code());
        note.setContent("由 DemoTenantInitializer 在新租户开通时创建,租户=" + tenant.name());
        noteMapper.insert(note);
        log.info("租户初始化完成 tenant={} note={}", tenant.code(), note.getId());
    }
}
