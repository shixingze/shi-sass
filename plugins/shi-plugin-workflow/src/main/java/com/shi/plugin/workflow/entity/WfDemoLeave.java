package com.shi.plugin.workflow.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.shi.saas.framework.mybatis.TenantBaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 演示用的业务表:请假单。
 *
 * <p>它代表"任意一个业务模块":自己建表、自己维护业务状态,流程只是它的一个协作方。
 * 注意这里没有 {@code process_instance_id} 之类的字段——绑定关系在 {@link WfBinding} 里。
 */
@Getter
@Setter
@TableName("plugin_wf_demo_leave")
public class WfDemoLeave extends TenantBaseEntity {

    private String title;

    private Integer days;

    private String reason;

    /** 1=审批中 2=已通过 3=已驳回 4=已撤回。 */
    private Integer status;

    private Long applicantId;

    private String applicantName;
}
