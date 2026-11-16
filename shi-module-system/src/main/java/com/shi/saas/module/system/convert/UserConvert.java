package com.shi.saas.module.system.convert;

import com.shi.saas.framework.mapstruct.ShiMapperConfig;
import com.shi.saas.module.system.dto.role.RoleBrief;
import com.shi.saas.module.system.dto.user.UserResp;
import com.shi.saas.module.system.entity.SysRole;
import com.shi.saas.module.system.entity.SysUser;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

@Mapper(config = ShiMapperConfig.class)
public interface UserConvert {

    @Mapping(target = "mustChangePassword", expression = "java(Integer.valueOf(1).equals(user.getMustChangePassword()))")
    @Mapping(target = "roles", source = "roles")
    UserResp toResp(SysUser user, List<RoleBrief> roles);

    RoleBrief toBrief(SysRole role);
}
