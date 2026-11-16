package com.shi.saas.module.system.service;

import com.shi.saas.framework.audit.AuditDiff;
import com.shi.saas.framework.audit.AuditContext;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.shi.saas.common.api.CommonErrorCode;
import com.shi.saas.common.api.ShiException;
import com.shi.saas.module.system.convert.DeptConvert;
import com.shi.saas.module.system.dto.dept.DeptCreateReq;
import com.shi.saas.module.system.dto.dept.DeptResp;
import com.shi.saas.module.system.dto.dept.DeptUpdateReq;
import com.shi.saas.module.system.entity.SysDept;
import com.shi.saas.module.system.mapper.SysDeptMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 部门服务。M0 用来验证:租户隔离、逻辑删除、乐观锁、MapStruct 转换这条完整链路。
 * 所有查询都经过租户拦截器,跨租户的 id 读不到(表现为"不存在")。
 */
@Service
public class DeptService {

    private final SysDeptMapper mapper;
    private final DeptConvert convert;

    public DeptService(SysDeptMapper mapper, DeptConvert convert) {
        this.mapper = mapper;
        this.convert = convert;
    }

    /** 只返回当前用户数据范围内的部门。 */
    public List<DeptResp> list() {
        return convert.toRespList(mapper.selectVisible());
    }

    public DeptResp get(Long id) {
        return convert.toResp(require(id));
    }

    @Transactional
    public DeptResp create(DeptCreateReq req) {
        SysDept entity = convert.toEntity(req);
        entity.setAncestors(ancestorsOf(req.parentId()));
        entity.setStatus(0);
        if (entity.getSort() == null) {
            entity.setSort(0);
        }
        mapper.insert(entity);
        AuditContext.bizId(entity.getId());
        AuditContext.changes(AuditDiff.of(null, entity));
        return convert.toResp(entity);
    }

    @Transactional
    public DeptResp update(Long id, DeptUpdateReq req) {
        SysDept entity = require(id);
        // convert.update 会直接修改 entity(同一个会话缓存对象),先做一份快照用于审计比对
        SysDept before = snapshot(entity);
        convert.update(req, entity);
        if (mapper.updateById(entity) == 0) {
            // 乐观锁:他人已修改
            throw new ShiException(CommonErrorCode.CONFLICT);
        }
        SysDept after = require(id);
        AuditContext.changes(AuditDiff.of(before, after));
        return convert.toResp(after);
    }

    @Transactional
    public void delete(Long id) {
        SysDept entityForAudit = require(id);
        boolean hasChildren = mapper.exists(new LambdaQueryWrapper<SysDept>().eq(SysDept::getParentId, id));
        if (hasChildren) {
            throw new ShiException(CommonErrorCode.CONFLICT, "存在子部门,不能删除");
        }
        mapper.deleteById(id);
        AuditContext.changes(AuditDiff.of(entityForAudit, null));
    }

    private static SysDept snapshot(SysDept source) {
        SysDept copy = new SysDept();
        copy.setParentId(source.getParentId());
        copy.setAncestors(source.getAncestors());
        copy.setName(source.getName());
        copy.setSort(source.getSort());
        copy.setLeaderId(source.getLeaderId());
        copy.setStatus(source.getStatus());
        return copy;
    }

    /** 读取/修改/删除/挂载子部门前都经过数据范围:范围外的部门一律表现为"不存在"。 */
    private SysDept require(Long id) {
        SysDept entity = mapper.selectVisibleById(id);
        if (entity == null) {
            throw new ShiException(CommonErrorCode.NOT_FOUND);
        }
        return entity;
    }

    private String ancestorsOf(Long parentId) {
        if (parentId == 0L) {
            return ",";
        }
        SysDept parent = require(parentId);
        return parent.getAncestors() + parent.getId() + ",";
    }
}
