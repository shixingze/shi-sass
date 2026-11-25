package com.shi.plugin.workflow.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.shi.saas.framework.mybatis.AppendOnlyEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 流程流转记录(只追加)。
 *
 * <p>既是审计也是"流程图进度回放"的数据源:实例详情里的时间线、节点状态都由它算出来。
 * 用 {@link AppendOnlyEntity} 是因为它属于日志类表——没有逻辑删除与乐观锁。
 */
@Getter
@Setter
@TableName("plugin_wf_operation")
public class WfOperation extends AppendOnlyEntity {

    private Long instanceId;

    private Long taskId;

    private String nodeId;

    private String nodeName;

    /** START / ENTER / APPROVE / REJECT / WITHDRAW / COMPLETE / CANCEL。 */
    private String action;

    private Long operatorId;

    private String operatorName;

    private String commentText;

    /** 本次流转带来的变量快照或业务载荷(JSON,可选)。 */
    private String detailJson;
}
