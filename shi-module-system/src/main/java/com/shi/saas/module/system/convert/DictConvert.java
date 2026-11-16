package com.shi.saas.module.system.convert;

import com.shi.saas.framework.mapstruct.ShiMapperConfig;
import com.shi.saas.module.system.dto.dict.DictDataResp;
import com.shi.saas.module.system.dto.dict.DictOptionResp;
import com.shi.saas.module.system.dto.dict.DictTypeResp;
import com.shi.saas.module.system.entity.SysDictData;
import com.shi.saas.module.system.entity.SysDictType;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(config = ShiMapperConfig.class)
public interface DictConvert {

    DictTypeResp toResp(SysDictType entity);

    List<DictTypeResp> toTypeRespList(List<SysDictType> list);

    DictDataResp toResp(SysDictData entity);

    List<DictDataResp> toDataRespList(List<SysDictData> list);

    DictOptionResp toOption(SysDictData entity);

    List<DictOptionResp> toOptionList(List<SysDictData> list);
}
