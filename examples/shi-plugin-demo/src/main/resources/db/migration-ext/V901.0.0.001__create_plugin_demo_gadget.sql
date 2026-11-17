-- 目的:示例插件的业务表
--
-- 版本号约定(见 docs/16-plugin-development.md):插件脚本与核心扩展脚本共用 flyway_schema_history_ext,
-- 首段是"插件版本块"。示例插件占 901,业务插件请向项目负责人申请自己的块,不要复用。
--
-- 注意:本脚本只建插件自己的表。菜单与权限点不能写在这里——
-- 扩展迁移操作 sys_ 表会在启动时被 ExtMigrationLinter 拒绝,插件菜单请用 PluginMenuContributor 声明。

CREATE TABLE IF NOT EXISTS `plugin_demo_gadget` (
  `id`         BIGINT       NOT NULL COMMENT '主键',
  `tenant_id`  BIGINT       NOT NULL COMMENT '租户ID',
  `name`       VARCHAR(64)  NOT NULL COMMENT '名称',
  `spec`       VARCHAR(128) NULL COMMENT '规格',
  `status`     TINYINT      NOT NULL DEFAULT 0 COMMENT '状态:0启用 1停用',
  `remark`     VARCHAR(255) NULL COMMENT '备注',
  `created_by` BIGINT       NULL COMMENT '创建人',
  `created_at` DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  `updated_by` BIGINT       NULL COMMENT '更新人',
  `updated_at` DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间(UTC)',
  `deleted`    BIGINT       NOT NULL DEFAULT 0 COMMENT '逻辑删除:0=正常,删除时写入本行id',
  `version`    INT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_name` (`tenant_id`, `name`, `deleted`),
  KEY `idx_tenant_created` (`tenant_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='示例插件业务表';
