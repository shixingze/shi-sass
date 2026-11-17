package com.shi.plugin.demo.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shi.plugin.demo.entity.DemoGadget;
import org.apache.ibatis.annotations.Mapper;

/** 插件 Mapper。由插件的自动配置类 {@code @MapperScan} 扫到,主应用不需要改扫描配置。 */
@Mapper
public interface DemoGadgetMapper extends BaseMapper<DemoGadget> {
}
