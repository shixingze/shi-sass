package com.shi.saas.module.system.convert;

import com.shi.saas.framework.mapstruct.ShiMapperConfig;
import com.shi.saas.module.system.dto.tenant.PackageBrief;
import com.shi.saas.module.system.dto.tenant.PackageResp;
import com.shi.saas.module.system.entity.SysTenantPackage;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(config = ShiMapperConfig.class)
public interface PackageConvert {

    @Mapping(target = "builtin", expression = "java(Long.valueOf(1L).equals(entity.getId()))")
    @Mapping(target = "tenantCount", source = "tenantCount")
    PackageResp toResp(SysTenantPackage entity, long tenantCount);

    PackageBrief toBrief(SysTenantPackage entity);
}
