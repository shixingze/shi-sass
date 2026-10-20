package com.shi.saas.module.system.dto;

import java.util.List;

/** 套餐详情:基本信息 + 包含的菜单。 */
public record PackageDetailResp(PackageResp pkg, List<Long> menuIds) {
}
