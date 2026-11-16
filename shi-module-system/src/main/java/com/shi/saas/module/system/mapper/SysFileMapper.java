package com.shi.saas.module.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shi.saas.module.system.entity.SysFile;

/** 文件元数据。租户条件由 MyBatis-Plus 租户拦截器统一追加,这里不手写 tenant_id。 */
public interface SysFileMapper extends BaseMapper<SysFile> {
}
