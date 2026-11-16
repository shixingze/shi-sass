package com.shi.saas.module.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.shi.saas.framework.dataclass.DataClass;
import com.shi.saas.framework.dataclass.Level;
import com.shi.saas.framework.mybatis.TenantBaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 文件元数据(租户表)。
 * <p>内容本身不进库:只有存储位置({@code storageType + storageKey})与摘要({@code sha256})。
 * 这样元数据可以参与事务、审计与权限校验,大文件走流式读写,不占数据库连接和内存。
 */
@Getter
@Setter
@TableName("sys_file")
public class SysFile extends TenantBaseEntity {

    /** 原始文件名,仅用于展示与下载时的 Content-Disposition;不参与存储路径。 */
    @DataClass(value = Level.INTERNAL, label = "文件名")
    private String name;
    /** 小写扩展名,不含点。 */
    @DataClass(value = Level.PUBLIC, label = "扩展名")
    private String extension;
    /** 服务端判定的内容类型(已做魔数校验),不使用浏览器上报值。 */
    @DataClass(value = Level.PUBLIC, label = "内容类型")
    private String contentType;
    @DataClass(value = Level.PUBLIC, label = "大小(字节)")
    private Long sizeBytes;
    /** 内容 SHA-256(小写十六进制),用于完整性校验与排查文件被替换。 */
    @DataClass(value = Level.INTERNAL, label = "SHA-256")
    private String sha256;
    @DataClass(value = Level.INTERNAL, label = "存储类型")
    private String storageType;
    @DataClass(value = Level.INTERNAL, label = "存储键")
    private String storageKey;
    /** 业务类型(如 avatar、contract),便于按用途筛选与后续做保留策略。 */
    @DataClass(value = Level.PUBLIC, label = "业务类型")
    private String bizType;
    @DataClass(value = Level.INTERNAL, label = "业务ID")
    private String bizId;
    @DataClass(value = Level.PUBLIC, label = "备注")
    private String remark;
}
