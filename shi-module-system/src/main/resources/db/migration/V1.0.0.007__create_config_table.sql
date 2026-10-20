-- 目的:租户级参数配置。sensitive=1 的值在接口返回时脱敏,在审计中不记录

CREATE TABLE IF NOT EXISTS `sys_config` (
  `id`           BIGINT        NOT NULL COMMENT '主键',
  `tenant_id`    BIGINT        NOT NULL COMMENT '租户ID',
  `config_key`   VARCHAR(128)  NOT NULL COMMENT '参数键',
  `config_value` VARCHAR(2048) NOT NULL COMMENT '参数值',
  `name`         VARCHAR(100)  NOT NULL COMMENT '参数名称',
  `sensitive`    TINYINT       NOT NULL DEFAULT 0 COMMENT '是否敏感:0否 1是',
  `remark`       VARCHAR(255)  NULL COMMENT '备注',
  `created_by`   BIGINT        NULL COMMENT '创建人',
  `created_at`   DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  `updated_by`   BIGINT        NULL COMMENT '更新人',
  `updated_at`   DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间(UTC)',
  `deleted`      BIGINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除:0=正常,删除时写入本行id',
  `version`      INT           NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_key` (`tenant_id`, `config_key`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='参数配置';
