-- 目的:租户与套餐(全局表,不含 tenant_id)
-- 可重复执行:是(IF NOT EXISTS)

CREATE TABLE IF NOT EXISTS `sys_tenant_package` (
  `id`         BIGINT       NOT NULL COMMENT '主键',
  `name`       VARCHAR(64)  NOT NULL COMMENT '套餐名称',
  `status`     TINYINT      NOT NULL DEFAULT 0 COMMENT '状态:0启用 1停用',
  `remark`     VARCHAR(255) NULL COMMENT '备注',
  `created_by` BIGINT       NULL COMMENT '创建人',
  `created_at` DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  `updated_by` BIGINT       NULL COMMENT '更新人',
  `updated_at` DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间(UTC)',
  `deleted`    BIGINT       NOT NULL DEFAULT 0 COMMENT '逻辑删除:0=正常,删除时写入本行id',
  `version`    INT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_name` (`name`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='租户套餐';

CREATE TABLE IF NOT EXISTS `sys_tenant` (
  `id`            BIGINT       NOT NULL COMMENT '主键,即租户ID',
  `code`          VARCHAR(32)  NOT NULL COMMENT '租户编码(登录时使用,全局唯一)',
  `name`          VARCHAR(64)  NOT NULL COMMENT '租户名称',
  `package_id`    BIGINT       NOT NULL COMMENT '套餐ID',
  `contact_name`  VARCHAR(64)  NULL COMMENT '联系人',
  `contact_phone` VARCHAR(32)  NULL COMMENT '联系电话',
  `domain`        VARCHAR(128) NULL COMMENT '绑定域名',
  `max_users`     INT          NOT NULL DEFAULT -1 COMMENT '账号数量上限,-1不限',
  `expire_at`     DATETIME(3)  NULL COMMENT '过期时间(UTC),NULL永久有效',
  `status`        TINYINT      NOT NULL DEFAULT 0 COMMENT '状态:0启用 1停用',
  `remark`        VARCHAR(255) NULL COMMENT '备注',
  `created_by`    BIGINT       NULL COMMENT '创建人',
  `created_at`    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  `updated_by`    BIGINT       NULL COMMENT '更新人',
  `updated_at`    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间(UTC)',
  `deleted`       BIGINT       NOT NULL DEFAULT 0 COMMENT '逻辑删除:0=正常,删除时写入本行id',
  `version`       INT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_code` (`code`, `deleted`),
  UNIQUE KEY `uk_domain` (`domain`, `deleted`),
  KEY `idx_package` (`package_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='租户';
