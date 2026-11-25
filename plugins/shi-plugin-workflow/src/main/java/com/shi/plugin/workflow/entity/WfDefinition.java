package com.shi.plugin.workflow.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.shi.saas.framework.mybatis.TenantBaseEntity;
import lombok.Getter;
import lombok.Setter;

/** 流程定义(一张"逻辑流程",一个 key 对应多条版本快照)。 */
@Getter
@Setter
@TableName("plugin_wf_definition")
public class WfDefinition extends TenantBaseEntity {

    /** 业务键,唯一。流程实例按它 + 版本号启动。 */
    private String defKey;

    private String name;

    /** 分类,用于列表筛选(例如"人事 / 采购")。 */
    private String category;

    /** 0=未发布(只有草稿) 1=已发布。 */
    private Integer status;

    private String remark;

    /** 已存在的最大版本号(含草稿)。 */
    private Integer latestVersion;

    /** 当前生效的版本号;null 表示从未发布。 */
    private Integer publishedVersion;
}
