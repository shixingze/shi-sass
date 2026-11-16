package com.shi.saas.module.system.convert;

import com.shi.saas.framework.mapstruct.ShiMapperConfig;
import com.shi.saas.module.system.dto.tenant.TenantResp;
import com.shi.saas.module.system.entity.SysTenant;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(config = ShiMapperConfig.class)
public interface TenantConvert {

    @Mapping(target = "packageName", source = "packageName")
    @Mapping(target = "platform", expression = "java(Long.valueOf(1L).equals(tenant.getId()))")
    TenantResp toResp(SysTenant tenant, String packageName);
}
