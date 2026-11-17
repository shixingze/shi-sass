package com.shi.plugin.demo.convert;

import com.shi.plugin.demo.dto.GadgetResp;
import com.shi.plugin.demo.entity.DemoGadget;
import com.shi.saas.framework.mapstruct.ShiMapperConfig;
import org.mapstruct.Mapper;

import java.util.List;

/** 对象转换统一走 MapStruct(编译期生成,无反射;目标字段漏映射会直接编译失败)。 */
@Mapper(config = ShiMapperConfig.class)
public interface GadgetConvert {

    GadgetResp toResp(DemoGadget entity);

    List<GadgetResp> toRespList(List<DemoGadget> list);
}
