package com.shi.saas.module.system.dto.job;

import java.util.List;

/** 任务表单需要的静态信息:cron 解释所用的时区,以及可选的处理器。 */
public record JobMetaResp(String timezone, List<HandlerBrief> handlers) {

    public record HandlerBrief(String name, String description) {
    }
}
