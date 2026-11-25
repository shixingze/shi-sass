package com.shi.plugin.workflow.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.shi.saas.framework.mybatis.TenantBaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 业务绑定表 —— 国内工作流"长在业务里"的落点。
 *
 * <p>业务表里<b>一个流程字段都不加</b>:哪个单据对应哪个流程实例,只在这张表里记一次。
 * 好处是业务表可以独立演进,流程也可以独立换版本,两边只通过这张表和 SPI 通信。
 */
@Getter
@Setter
@TableName("plugin_wf_binding")
public class WfBinding extends TenantBaseEntity {

    /** 业务类型,例如 leave / inspection_order。 */
    private String bizType;

    /** 业务主键(字符串,兼容 Long 与业务编码)。 */
    private String bizId;

    private Long instanceId;

    /** 流程侧的业务状态镜像:RUNNING / COMPLETED / REJECTED / WITHDRAWN。 */
    private String bizStatus;
}
