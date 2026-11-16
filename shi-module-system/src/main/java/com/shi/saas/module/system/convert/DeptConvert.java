package com.shi.saas.module.system.convert;

import com.shi.saas.framework.mapstruct.IgnoreTenantBaseFields;
import com.shi.saas.framework.mapstruct.ShiMapperConfig;
import com.shi.saas.module.system.dto.dept.DeptCreateReq;
import com.shi.saas.module.system.dto.dept.DeptResp;
import com.shi.saas.module.system.dto.dept.DeptUpdateReq;
import com.shi.saas.module.system.entity.SysDept;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

import java.util.List;

@Mapper(config = ShiMapperConfig.class)
public interface DeptConvert {

    DeptResp toResp(SysDept entity);

    List<DeptResp> toRespList(List<SysDept> list);

    /** ancestors、status 由 Service 计算/设置,不接受客户端输入。 */
    @IgnoreTenantBaseFields
    @Mapping(target = "ancestors", ignore = true)
    @Mapping(target = "status", ignore = true)
    SysDept toEntity(DeptCreateReq req);

    /** 只覆盖请求中出现的字段(null 不覆盖)。 */
    @IgnoreTenantBaseFields
    @Mapping(target = "parentId", ignore = true)
    @Mapping(target = "ancestors", ignore = true)
    void update(DeptUpdateReq req, @MappingTarget SysDept entity);
}
