-- 目的:部门树(租户表)。ancestors 为祖先路径,形如 ',100,101,',用于子树查询

CREATE TABLE IF NOT EXISTS `sys_dept` (
  `id`         BIGINT       NOT NULL COMMENT '主键',
  `tenant_id`  BIGINT       NOT NULL COMMENT '租户ID',
  `parent_id`  BIGINT       NOT NULL DEFAULT 0 COMMENT '父部门ID,0为根',
  `ancestors`  VARCHAR(512) NOT NULL DEFAULT ',' COMMENT '祖先路径',
  `name`       VARCHAR(64)  NOT NULL COMMENT '部门名称',
  `sort`       INT          NOT NULL DEFAULT 0 COMMENT '排序',
  `leader_id`  BIGINT       NULL COMMENT '负责人用户ID',
  `status`     TINYINT      NOT NULL DEFAULT 0 COMMENT '状态:0启用 1停用',
  `created_by` BIGINT       NULL COMMENT '创建人',
  `created_at` DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  `updated_by` BIGINT       NULL COMMENT '更新人',
  `updated_at` DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间(UTC)',
  `deleted`    BIGINT       NOT NULL DEFAULT 0 COMMENT '逻辑删除:0=正常,删除时写入本行id',
  `version`    INT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_parent_name` (`tenant_id`, `parent_id`, `name`, `deleted`),
  KEY `idx_tenant_parent` (`tenant_id`, `parent_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='部门';
