package com.shi.saas.module.system.service;

import com.shi.saas.framework.audit.AuditDiff;
import com.shi.saas.framework.audit.AuditContext;
import com.shi.saas.module.system.policy.PlatformGuard;
import com.shi.saas.common.util.Like;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.PageResult;
import com.shi.saas.common.api.ShiException;
import com.shi.saas.module.system.convert.DictConvert;
import com.shi.saas.module.system.dto.dict.DictDataCreateReq;
import com.shi.saas.module.system.dto.dict.DictDataResp;
import com.shi.saas.module.system.dto.dict.DictDataUpdateReq;
import com.shi.saas.module.system.dto.dict.DictOptionResp;
import com.shi.saas.module.system.dto.dict.DictTypeCreateReq;
import com.shi.saas.module.system.dto.dict.DictTypeQuery;
import com.shi.saas.module.system.dto.dict.DictTypeResp;
import com.shi.saas.module.system.dto.dict.DictTypeUpdateReq;
import com.shi.saas.module.system.entity.SysDictData;
import com.shi.saas.module.system.entity.SysDictType;
import com.shi.saas.module.system.mapper.SysDictDataMapper;
import com.shi.saas.module.system.mapper.SysDictTypeMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 字典。字典是全局数据:所有租户可读,只有平台租户可改({@link PlatformGuard})。
 * 读写权限点仍然独立声明,平台租户的普通操作员也需要被授予相应权限。
 */
@Service
public class DictService {

    private final SysDictTypeMapper typeMapper;
    private final SysDictDataMapper dataMapper;
    private final DictConvert convert;

    public DictService(SysDictTypeMapper typeMapper, SysDictDataMapper dataMapper, DictConvert convert) {
        this.typeMapper = typeMapper;
        this.dataMapper = dataMapper;
        this.convert = convert;
    }

    // ------------------------------------------------------------------ 类型

    public PageResult<DictTypeResp> pageTypes(DictTypeQuery query) {
        String keyword = Like.escape(query.keyword());
        LambdaQueryWrapper<SysDictType> wrapper = new LambdaQueryWrapper<SysDictType>()
                .and(keyword != null, w -> w.like(SysDictType::getType, keyword).or().like(SysDictType::getName, keyword))
                .orderByAsc(SysDictType::getType);
        Page<SysDictType> page = typeMapper.selectPage(Page.of(query.page(), query.size()), wrapper);
        return new PageResult<>(convert.toTypeRespList(page.getRecords()), page.getTotal(), page.getCurrent(), page.getSize());
    }

    @Transactional
    public DictTypeResp createType(DictTypeCreateReq req) {
        PlatformGuard.requirePlatformTenant();
        SysDictType entity = new SysDictType();
        entity.setType(req.type());
        entity.setName(req.name().trim());
        entity.setStatus(0);
        entity.setRemark(req.remark());
        typeMapper.insert(entity);
        AuditContext.bizId(entity.getId());
        AuditContext.changes(AuditDiff.of(null, entity));
        return convert.toResp(entity);
    }

    @Transactional
    public DictTypeResp updateType(Long id, DictTypeUpdateReq req) {
        PlatformGuard.requirePlatformTenant();
        SysDictType current = requireType(id);
        SysDictType patch = new SysDictType();
        patch.setId(id);
        patch.setVersion(current.getVersion());
        patch.setName(req.name() == null ? null : req.name().trim());
        patch.setStatus(req.status());
        patch.setRemark(req.remark());
        if (typeMapper.updateById(patch) == 0) {
            throw new ShiException(CommonErrorCode.CONFLICT);
        }
        SysDictType after = requireType(id);
        AuditContext.changes(AuditDiff.of(current, after));
        return convert.toResp(after);
    }

    @Transactional
    public void deleteType(Long id) {
        PlatformGuard.requirePlatformTenant();
        SysDictType type = requireType(id);
        if (dataMapper.exists(new LambdaQueryWrapper<SysDictData>().eq(SysDictData::getDictType, type.getType()))) {
            throw new ShiException(CommonErrorCode.CONFLICT, "字典类型下还有字典数据,请先删除");
        }
        typeMapper.deleteById(id);
        AuditContext.changes(AuditDiff.of(type, null));
    }

    // ------------------------------------------------------------------ 数据

    public List<DictDataResp> listData(String dictType) {
        return convert.toDataRespList(dataMapper.selectList(new LambdaQueryWrapper<SysDictData>()
                .eq(SysDictData::getDictType, dictType)
                .orderByAsc(SysDictData::getSort).orderByAsc(SysDictData::getId)));
    }

    /** 启用的条目,供前端下拉与标签使用。 */
    public List<DictOptionResp> options(String dictType) {
        return convert.toOptionList(dataMapper.selectList(new LambdaQueryWrapper<SysDictData>()
                .eq(SysDictData::getDictType, dictType)
                .eq(SysDictData::getStatus, 0)
                .orderByAsc(SysDictData::getSort).orderByAsc(SysDictData::getId)));
    }

    @Transactional
    public DictDataResp createData(DictDataCreateReq req) {
        PlatformGuard.requirePlatformTenant();
        boolean typeExists = typeMapper.exists(new LambdaQueryWrapper<SysDictType>().eq(SysDictType::getType, req.dictType()));
        if (!typeExists) {
            throw new ShiException(CommonErrorCode.BAD_REQUEST, "字典类型不存在");
        }
        SysDictData entity = new SysDictData();
        entity.setDictType(req.dictType());
        entity.setLabel(req.label().trim());
        entity.setValue(req.value().trim());
        entity.setSort(req.sort() == null ? 0 : req.sort());
        entity.setColor(req.color());
        entity.setStatus(0);
        entity.setRemark(req.remark());
        dataMapper.insert(entity);
        AuditContext.bizId(entity.getId());
        AuditContext.changes(AuditDiff.of(null, entity));
        return convert.toResp(entity);
    }

    @Transactional
    public DictDataResp updateData(Long id, DictDataUpdateReq req) {
        PlatformGuard.requirePlatformTenant();
        SysDictData current = requireData(id);
        SysDictData patch = new SysDictData();
        patch.setId(id);
        patch.setVersion(current.getVersion());
        patch.setLabel(req.label() == null ? null : req.label().trim());
        patch.setSort(req.sort());
        patch.setColor(req.color());
        patch.setStatus(req.status());
        patch.setRemark(req.remark());
        if (dataMapper.updateById(patch) == 0) {
            throw new ShiException(CommonErrorCode.CONFLICT);
        }
        SysDictData after = requireData(id);
        AuditContext.changes(AuditDiff.of(current, after));
        return convert.toResp(after);
    }

    @Transactional
    public void deleteData(Long id) {
        PlatformGuard.requirePlatformTenant();
        SysDictData data = requireData(id);
        dataMapper.deleteById(id);
        AuditContext.changes(AuditDiff.of(data, null));
    }

    private SysDictType requireType(Long id) {
        SysDictType entity = typeMapper.selectById(id);
        if (entity == null) {
            throw new ShiException(CommonErrorCode.NOT_FOUND);
        }
        return entity;
    }

    private SysDictData requireData(Long id) {
        SysDictData entity = dataMapper.selectById(id);
        if (entity == null) {
            throw new ShiException(CommonErrorCode.NOT_FOUND);
        }
        return entity;
    }
}
