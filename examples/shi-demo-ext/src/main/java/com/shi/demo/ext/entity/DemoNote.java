package com.shi.demo.ext.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.shi.saas.framework.mybatis.TenantBaseEntity;
import lombok.Getter;
import lombok.Setter;

/** 扩展项目自己的租户业务表:继承核心的 TenantBaseEntity 即自动获得租户隔离、逻辑删除、乐观锁。 */
@Getter
@Setter
@TableName("demo_note")
public class DemoNote extends TenantBaseEntity {

    private String title;
    private String content;
}
