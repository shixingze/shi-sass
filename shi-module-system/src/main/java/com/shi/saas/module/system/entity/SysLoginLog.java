package com.shi.saas.module.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.shi.saas.framework.mybatis.AppendOnlyEntity;
import lombok.Getter;
import lombok.Setter;

/** 登录日志(只追加)。租户无法解析的失败记录 tenant_id 为 0。 */
@Getter
@Setter
@TableName("sys_login_log")
public class SysLoginLog extends AppendOnlyEntity {

    private Long userId;
    private String username;
    /** 1 成功,0 失败。 */
    private Integer success;
    private String failReason;
    private String clientIp;
    private String userAgent;
    private String traceId;
}
