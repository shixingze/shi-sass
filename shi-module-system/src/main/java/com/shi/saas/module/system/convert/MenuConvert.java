package com.shi.saas.module.system.convert;

import com.shi.saas.framework.mapstruct.ShiMapperConfig;
import com.shi.saas.module.system.dto.menu.MenuNodeResp;
import com.shi.saas.module.system.dto.menu.MenuResp;
import com.shi.saas.module.system.entity.SysMenu;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

@Mapper(config = ShiMapperConfig.class)
public interface MenuConvert {

    /** 迁移脚本里的内置菜单使用小于 10000 的固定 ID(雪花 ID 远大于此)。 */
    long SEED_ID_LIMIT = 10_000L;

    @Mapping(target = "seed", expression = "java(entity.getId() != null && entity.getId() < SEED_ID_LIMIT)")
    MenuResp toResp(SysMenu entity);

    List<MenuResp> toRespList(List<SysMenu> entities);

    MenuNodeResp toNode(SysMenu entity);
}
