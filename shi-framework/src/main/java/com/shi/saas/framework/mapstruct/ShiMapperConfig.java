package com.shi.saas.framework.mapstruct;

import org.mapstruct.MapperConfig;
import org.mapstruct.MappingConstants;
import org.mapstruct.NullValuePropertyMappingStrategy;
import org.mapstruct.ReportingPolicy;

/**
 * 全项目统一的 MapStruct 配置(架构文档第 4.5 节)。
 * <ul>
 *   <li>目标字段漏映射 → 编译失败</li>
 *   <li>更新映射时源字段为 null 不覆盖目标</li>
 * </ul>
 */
@MapperConfig(
        componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.ERROR,
        unmappedSourcePolicy = ReportingPolicy.IGNORE,
        nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
public interface ShiMapperConfig {
}
