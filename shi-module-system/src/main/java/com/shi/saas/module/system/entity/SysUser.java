package com.shi.saas.module.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.shi.saas.framework.mybatis.TenantBaseEntity;
import com.shi.saas.framework.dataclass.DataClass;
import com.shi.saas.framework.dataclass.Level;
import com.shi.saas.framework.dataclass.MaskType;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 用户(租户表)。password 只存带算法前缀的哈希,任何 DTO 都不得包含该字段。 */
@Getter
@Setter
@TableName("sys_user")
public class SysUser extends TenantBaseEntity {

    @DataClass(value = Level.INTERNAL, label = "所属部门")
    private Long deptId;
    @DataClass(value = Level.PUBLIC, label = "登录名")
    private String username;
    @DataClass(value = Level.RESTRICTED, label = "密码")
    private String password;
    @DataClass(value = Level.INTERNAL, label = "昵称")
    private String nickname;
    @DataClass(value = Level.CONFIDENTIAL, mask = MaskType.EMAIL, label = "邮箱")
    private String email;
    @DataClass(value = Level.RESTRICTED, mask = MaskType.MOBILE, label = "手机号")
    private String mobile;
    @DataClass(value = Level.INTERNAL, label = "头像")
    private String avatar;
    /** 0 启用,1 停用。 */
    @DataClass(value = Level.INTERNAL, label = "状态")
    private Integer status;
    @DataClass(value = Level.INTERNAL, label = "须改密")
    private Integer mustChangePassword;
    @DataClass(value = Level.INTERNAL, label = "密码修改时间")
    private LocalDateTime passwordChangedAt;
    @DataClass(value = Level.INTERNAL, label = "连续登录失败次数")
    private Integer failedLoginCount;
    @DataClass(value = Level.INTERNAL, label = "锁定至")
    private LocalDateTime lockedUntil;
    @DataClass(value = Level.INTERNAL, label = "最后登录时间")
    private LocalDateTime lastLoginAt;
    @DataClass(value = Level.INTERNAL, label = "最后登录IP")
    private String lastLoginIp;
    @DataClass(value = Level.INTERNAL, label = "备注")
    private String remark;
}
