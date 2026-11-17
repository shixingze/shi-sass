package com.shi.plugin.demo.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.shi.plugin.demo.convert.GadgetConvert;
import com.shi.plugin.demo.dto.GadgetCreateReq;
import com.shi.plugin.demo.dto.GadgetQuery;
import com.shi.plugin.demo.dto.GadgetResp;
import com.shi.plugin.demo.dto.GadgetUpdateReq;
import com.shi.plugin.demo.entity.DemoGadget;
import com.shi.plugin.demo.mapper.DemoGadgetMapper;
import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.PageResult;
import com.shi.saas.common.api.ShiException;
import com.shi.saas.common.util.Like;
import com.shi.saas.framework.audit.AuditContext;
import com.shi.saas.framework.audit.AuditDiff;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 示例业务服务。
 *
 * <p>注意这里<b>没有</b>写任何租户条件:{@code tenant_id} 由框架的 MyBatis 拦截器自动追加,
 * 跨租户按 id 查询会自然查不到。插件代码不需要、也不应该自己拼租户条件(那是越权的开始)。
 */
@Service
public class GadgetService {

    private final DemoGadgetMapper mapper;
    private final GadgetConvert convert;

    public GadgetService(DemoGadgetMapper mapper, GadgetConvert convert) {
        this.mapper = mapper;
        this.convert = convert;
    }

    public PageResult<GadgetResp> page(GadgetQuery query) {
        String keyword = Like.escape(query.keyword());
        LambdaQueryWrapper<DemoGadget> wrapper = new LambdaQueryWrapper<DemoGadget>()
                .and(keyword != null, w -> w.like(DemoGadget::getName, keyword).or().like(DemoGadget::getSpec, keyword))
                .orderByDesc(DemoGadget::getCreatedAt);
        Page<DemoGadget> page = mapper.selectPage(Page.of(query.page(), query.size()), wrapper);
        return new PageResult<>(convert.toRespList(page.getRecords()), page.getTotal(), page.getCurrent(), page.getSize());
    }

    @Transactional
    public GadgetResp create(GadgetCreateReq req) {
        DemoGadget entity = new DemoGadget();
        entity.setName(req.name().trim());
        entity.setSpec(req.spec());
        entity.setRemark(req.remark());
        entity.setStatus(0);
        try {
            mapper.insert(entity);
        } catch (DuplicateKeyException e) {
            throw new ShiException(CommonErrorCode.CONFLICT, "同名示例已存在");
        }
        AuditContext.bizId(entity.getId());
        AuditContext.changes(AuditDiff.of(null, entity));
        return convert.toResp(entity);
    }

    @Transactional
    public GadgetResp update(Long id, GadgetUpdateReq req) {
        DemoGadget current = require(id);
        DemoGadget patch = new DemoGadget();
        patch.setId(id);
        // 带上读到的版本号:期间被别人改过就更新不到任何行,交给乐观锁报冲突,不做"后写覆盖先写"
        patch.setVersion(current.getVersion());
        patch.setName(req.name() == null ? null : req.name().trim());
        patch.setSpec(req.spec());
        patch.setStatus(req.status());
        patch.setRemark(req.remark());
        try {
            if (mapper.updateById(patch) == 0) {
                throw new ShiException(CommonErrorCode.CONFLICT);
            }
        } catch (DuplicateKeyException e) {
            throw new ShiException(CommonErrorCode.CONFLICT, "同名示例已存在");
        }
        DemoGadget after = require(id);
        AuditContext.changes(AuditDiff.of(current, after));
        return convert.toResp(after);
    }

    @Transactional
    public void delete(Long id) {
        DemoGadget current = require(id);
        mapper.deleteById(id);
        AuditContext.changes(AuditDiff.of(current, null));
    }

    public GadgetResp detail(Long id) {
        return convert.toResp(require(id));
    }

    private DemoGadget require(Long id) {
        DemoGadget entity = mapper.selectById(id);
        if (entity == null) {
            throw new ShiException(CommonErrorCode.NOT_FOUND);
        }
        return entity;
    }
}
