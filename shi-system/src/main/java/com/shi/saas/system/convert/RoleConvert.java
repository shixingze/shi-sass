package com.shi.saas.system.convert;

import com.shi.saas.framework.mapstruct.ShiMapperConfig;
import com.shi.saas.system.dto.menu.MenuNodeResp;
import com.shi.saas.system.dto.role.RoleBrief;
import com.shi.saas.system.dto.role.RoleResp;
import com.shi.saas.system.entity.SysMenu;
import com.shi.saas.system.entity.SysRole;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(config = ShiMapperConfig.class)
public interface RoleConvert {

    RoleResp toResp(SysRole role);

    List<RoleResp> toRespList(List<SysRole> roles);

    RoleBrief toBrief(SysRole role);

    MenuNodeResp toNode(SysMenu menu);
}
