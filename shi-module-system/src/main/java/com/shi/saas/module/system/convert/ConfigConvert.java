package com.shi.saas.module.system.convert;

import com.shi.saas.framework.mapstruct.ShiMapperConfig;
import com.shi.saas.module.system.dto.config.ConfigResp;
import com.shi.saas.module.system.entity.SysConfig;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(config = ShiMapperConfig.class)
public interface ConfigConvert {

    /** 值的脱敏由 Service 决定,这里原样映射;任何返回给前端的路径都必须经过 Service 的脱敏。 */
    @Mapping(target = "configValue", source = "configValue")
    ConfigResp toResp(SysConfig entity);
}
