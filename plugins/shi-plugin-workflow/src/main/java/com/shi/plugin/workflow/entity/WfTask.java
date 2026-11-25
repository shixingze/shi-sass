package com.shi.plugin.workflow.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.shi.saas.framework.mybatis.TenantBaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 人工待办任务。一条 token 停在 userTask 上就生成一条任务。 */
@Getter
@Setter
@TableName("plugin_wf_task")
public class WfTask extends TenantBaseEntity {

    private Long instanceId;

    private Long tokenId;

    private String nodeId;

    private String nodeName;

    /** 任务标题,默认取节点名;可扩展成"${starterName}的请假申请"。 */
    private String taskName;

    /** 指定办理人 id;为空表示"候选人池"(启动人 / 角色 / 部门 / 所有人)。 */
    private Long assigneeId;

    private String assigneeName;

    /** 办理人表达式,例如 starter / all / user:1001 / role:manager / dept:2。 */
    private String assigneeExpr;

    /** 业务表单标识,前端据此决定用哪个表单渲染。 */
    private String formKey;

    private LocalDateTime dueAt;

    /** PENDING / COMPLETED / REJECTED / CANCELLED。 */
    private String status;

    /** APPROVE / REJECT。 */
    private String outcome;

    private LocalDateTime claimedAt;

    private LocalDateTime completedAt;

    private Long completedBy;

    private String completedName;

    private String commentText;
}
