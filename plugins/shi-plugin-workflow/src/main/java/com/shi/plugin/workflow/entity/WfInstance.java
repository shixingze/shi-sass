package com.shi.plugin.workflow.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.shi.saas.framework.mybatis.TenantBaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 流程实例:一次"从发起到结束"的运行过程。 */
@Getter
@Setter
@TableName("plugin_wf_instance")
public class WfInstance extends TenantBaseEntity {

    private Long definitionId;

    private String defKey;

    private String defName;

    /** 启动时钉死的版本号。 */
    private Integer defVersion;

    /** 业务单据号(可空,用于按单号检索)。 */
    private String businessKey;

    private String bizType;

    private String bizId;

    /** RUNNING / COMPLETED / REJECTED / WITHDRAWN / TERMINATED。 */
    private String status;

    /** 流程变量(JSON)。 */
    private String variablesJson;

    private Long starterId;

    private String starterName;

    private LocalDateTime startedAt;

    private LocalDateTime endedAt;

    /** 当前停留的节点(逗号分隔),仅用于列表展示,权威数据是 token 表。 */
    private String currentNodes;
}
