package com.shi.plugin.workflow.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.shi.saas.framework.mybatis.TenantBaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 流程版本快照。
 *
 * <p>发布即冻结:实例启动时记录 {@code defVersion},之后永远按这一版快照执行,
 * 所以"改流程"不会影响在途单据——这是工作流最容易踩的坑之一。
 */
@Getter
@Setter
@TableName("plugin_wf_version")
public class WfVersion extends TenantBaseEntity {

    private Long definitionId;

    /**
     * 流程版本号(列名 def_version)。
     *
     * <p>刻意不叫 {@code version}:基类的 {@code version} 是 MyBatis-Plus 的乐观锁列,
     * 同名会让建表脚本出现两个 version 列,也会顶掉乐观锁语义。
     */
    private Integer defVersion;

    /** 0=草稿 1=已发布。 */
    private Integer status;

    /** 完整 JSON 契约。发布后不再修改。 */
    private String flowJson;

    private LocalDateTime publishedAt;

    private Long publishedBy;

    private String remark;
}
