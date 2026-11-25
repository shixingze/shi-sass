package com.shi.saas.system.convert;

import com.shi.saas.framework.mapstruct.ShiMapperConfig;
import com.shi.saas.system.dto.job.JobLogResp;
import com.shi.saas.system.dto.job.JobResp;
import com.shi.saas.system.entity.SysJob;
import com.shi.saas.system.entity.SysJobLog;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.time.LocalDateTime;

@Mapper(config = ShiMapperConfig.class)
public interface JobConvert {

    /** 下一次触发时间由 Service 按 cron 与时区计算后传入。 */
    @Mapping(target = "nextRunAt", source = "nextRunAt")
    JobResp toResp(SysJob entity, LocalDateTime nextRunAt);

    JobLogResp toLogResp(SysJobLog entity);
}
