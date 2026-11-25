package com.shi.plugin.workflow.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.shi.saas.framework.mybatis.TenantBaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 执行令牌 —— 自研引擎的核心数据结构。
 *
 * <p>一条 token 就是"一个正在流动的执行分支":到达某个节点后要么继续前进(ACTIVE → 转向下个节点),
 * 要么停在人工任务上等办(WAITING),要么结束(COMPLETED)。并行网关分叉就是在这里复制 token,
 * 汇聚就是把多个 token 合并成一个。
 */
@Getter
@Setter
@TableName("plugin_wf_token")
public class WfToken extends TenantBaseEntity {

    private Long instanceId;

    private String nodeId;

    /** ACTIVE / WAITING / COMPLETED / CANCELLED。 */
    private String status;

    private Long parentTokenId;

    private LocalDateTime arrivedAt;
}
