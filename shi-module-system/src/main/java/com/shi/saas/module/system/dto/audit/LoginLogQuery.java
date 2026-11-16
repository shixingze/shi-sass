package com.shi.saas.module.system.dto.audit;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.time.Instant;

/** 登录日志查询。success 为 true 只看成功,false 只看失败。from / to 同操作日志。 */
public record LoginLogQuery(
        @Size(max = 64) String username,
        @Size(max = 45) String clientIp,
        Boolean success,
        Instant from,
        Instant to,
        @Min(1) Integer page,
        @Min(1) @Max(200) Integer size) {

    public LoginLogQuery {
        page = page == null ? 1 : page;
        size = size == null ? 20 : size;
    }
}
