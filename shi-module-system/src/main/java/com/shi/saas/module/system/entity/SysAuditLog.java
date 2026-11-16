package com.shi.saas.module.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.shi.saas.framework.mybatis.AppendOnlyEntity;
import lombok.Getter;
import lombok.Setter;

/** 审计日志(只追加,数据库触发器禁止更新与删除)。JSON 列以文本读写。 */
@Getter
@Setter
@TableName("sys_audit_log")
public class SysAuditLog extends AppendOnlyEntity {

    private Integer actorType;
    private Long userId;
    private String username;
    private Long onBehalfOf;
    private String module;
    private String action;
    private Integer opType;
    private String bizType;
    private String bizId;
    private String httpMethod;
    private String requestUri;
    /** JSON 文本:已屏蔽敏感参数的查询串参数。 */
    private String requestParams;
    /** JSON 文本:[{field,label,old,new,level}]。 */
    private String changes;
    /** JSON 文本:扩展点(AuditEnricher)补充的上下文,不参与检索。 */
    private String context;
    private String clientIp;
    private String userAgent;
    private String traceId;
    private Integer resultCode;
    private String errorMessage;
    private Integer durationMs;
}
