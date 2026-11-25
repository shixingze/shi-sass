package com.shi.saas.system.convert;

import com.shi.saas.framework.mapstruct.ShiMapperConfig;
import com.shi.saas.system.dto.file.FileResp;
import com.shi.saas.system.entity.SysFile;
import org.mapstruct.Mapper;

/** 文件元数据 → 响应。 */
@Mapper(config = ShiMapperConfig.class)
public interface FileConvert {

    FileResp toResp(SysFile entity);
}
