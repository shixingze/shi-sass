-- 目的:角色、用户-角色、角色-部门(自定义数据范围)
-- data_scope: 1全部 2本部门及以下 3仅本部门 4仅本人 5自定义

CREATE TABLE IF NOT EXISTS `sys_role` (
  `id`         BIGINT       NOT NULL COMMENT '主键',
  `tenant_id`  BIGINT       NOT NULL COMMENT '租户ID',
  `code`       VARCHAR(64)  NOT NULL COMMENT '角色编码(租户内唯一)',
  `name`       VARCHAR(64)  NOT NULL COMMENT '角色名称',
  `type`       TINYINT      NOT NULL DEFAULT 2 COMMENT '类型:1内置 2自定义',
  `data_scope` TINYINT      NOT NULL DEFAULT 4 COMMENT '数据范围:1全部 2本部门及以下 3仅本部门 4仅本人 5自定义',
  `sort`       INT          NOT NULL DEFAULT 0 COMMENT '排序',
  `status`     TINYINT      NOT NULL DEFAULT 0 COMMENT '状态:0启用 1停用',
  `remark`     VARCHAR(255) NULL COMMENT '备注',
  `created_by` BIGINT       NULL COMMENT '创建人',
  `created_at` DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  `updated_by` BIGINT       NULL COMMENT '更新人',
  `updated_at` DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间(UTC)',
  `deleted`    BIGINT       NOT NULL DEFAULT 0 COMMENT '逻辑删除:0=正常,删除时写入本行id',
  `version`    INT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_code` (`tenant_id`, `code`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='角色';

CREATE TABLE IF NOT EXISTS `sys_user_role` (
  `tenant_id`  BIGINT      NOT NULL COMMENT '租户ID',
  `user_id`    BIGINT      NOT NULL COMMENT '用户ID',
  `role_id`    BIGINT      NOT NULL COMMENT '角色ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  PRIMARY KEY (`user_id`, `role_id`),
  KEY `idx_role` (`role_id`),
  KEY `idx_tenant` (`tenant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户-角色';

CREATE TABLE IF NOT EXISTS `sys_role_dept` (
  `tenant_id`  BIGINT      NOT NULL COMMENT '租户ID',
  `role_id`    BIGINT      NOT NULL COMMENT '角色ID',
  `dept_id`    BIGINT      NOT NULL COMMENT '部门ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  PRIMARY KEY (`role_id`, `dept_id`),
  KEY `idx_dept` (`dept_id`),
  KEY `idx_tenant` (`tenant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='角色-部门(自定义数据范围)';
