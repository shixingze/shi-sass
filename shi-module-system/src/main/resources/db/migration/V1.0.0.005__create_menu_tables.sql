-- 目的:菜单/按钮目录(全局表)、角色-菜单(租户表)、套餐-菜单(全局表)
-- type: 1目录 2菜单 3按钮;permission 在按钮/菜单上定义,形如 system:user:create

CREATE TABLE IF NOT EXISTS `sys_menu` (
  `id`         BIGINT       NOT NULL COMMENT '主键',
  `parent_id`  BIGINT       NOT NULL DEFAULT 0 COMMENT '父节点ID,0为根',
  `name`       VARCHAR(64)  NOT NULL COMMENT '名称(i18n key 或中文)',
  `type`       TINYINT      NOT NULL COMMENT '类型:1目录 2菜单 3按钮',
  `permission` VARCHAR(128) NULL COMMENT '权限标识',
  `path`       VARCHAR(200) NULL COMMENT '路由路径',
  `component`  VARCHAR(255) NULL COMMENT '前端组件路径',
  `icon`       VARCHAR(100) NULL COMMENT '图标',
  `sort`       INT          NOT NULL DEFAULT 0 COMMENT '排序',
  `visible`    TINYINT      NOT NULL DEFAULT 1 COMMENT '是否显示:0否 1是',
  `keep_alive` TINYINT      NOT NULL DEFAULT 1 COMMENT '是否缓存:0否 1是',
  `status`     TINYINT      NOT NULL DEFAULT 0 COMMENT '状态:0启用 1停用',
  `created_by` BIGINT       NULL COMMENT '创建人',
  `created_at` DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  `updated_by` BIGINT       NULL COMMENT '更新人',
  `updated_at` DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间(UTC)',
  `deleted`    BIGINT       NOT NULL DEFAULT 0 COMMENT '逻辑删除:0=正常,删除时写入本行id',
  `version`    INT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_permission` (`permission`, `deleted`),
  KEY `idx_parent` (`parent_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='菜单与权限点(全局)';

CREATE TABLE IF NOT EXISTS `sys_role_menu` (
  `tenant_id`  BIGINT      NOT NULL COMMENT '租户ID',
  `role_id`    BIGINT      NOT NULL COMMENT '角色ID',
  `menu_id`    BIGINT      NOT NULL COMMENT '菜单ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  PRIMARY KEY (`role_id`, `menu_id`),
  KEY `idx_menu` (`menu_id`),
  KEY `idx_tenant` (`tenant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='角色-菜单';

CREATE TABLE IF NOT EXISTS `sys_package_menu` (
  `package_id` BIGINT      NOT NULL COMMENT '套餐ID',
  `menu_id`    BIGINT      NOT NULL COMMENT '菜单ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  PRIMARY KEY (`package_id`, `menu_id`),
  KEY `idx_menu` (`menu_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='套餐-菜单(全局)';
