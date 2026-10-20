-- 目的:示例扩展表(租户表)。扩展迁移不得操作 sys_ 前缀的核心表,
--       只通过 tenant_id / user_id 等字段做逻辑引用。

CREATE TABLE IF NOT EXISTS `demo_note` (
  `id`         BIGINT        NOT NULL COMMENT '主键',
  `tenant_id`  BIGINT        NOT NULL COMMENT '租户ID',
  `title`      VARCHAR(128)  NOT NULL COMMENT '标题',
  `content`    VARCHAR(2000) NULL COMMENT '内容',
  `created_by` BIGINT        NULL COMMENT '创建人',
  `created_at` DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  `updated_by` BIGINT        NULL COMMENT '更新人',
  `updated_at` DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间(UTC)',
  `deleted`    BIGINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除:0=正常,删除时写入本行id',
  `version`    INT           NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_title` (`tenant_id`, `title`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='示例:租户备注';
