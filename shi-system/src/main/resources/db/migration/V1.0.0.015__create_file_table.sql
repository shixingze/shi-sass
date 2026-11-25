-- 目的:本地化文件存储的元数据表与菜单权限
-- 文件内容保存在 shi.storage.local.root(默认 ./data/files),本表只记录存储位置、摘要与业务归属
-- sys_file 是租户表:tenant_id 由框架在插入时强制写入,查询由租户拦截器自动追加条件

CREATE TABLE IF NOT EXISTS `sys_file` (
  `id`           BIGINT       NOT NULL COMMENT '主键',
  `tenant_id`    BIGINT       NOT NULL COMMENT '租户ID',
  `name`         VARCHAR(255) NOT NULL COMMENT '原始文件名(仅用于展示与下载,不参与存储路径)',
  `extension`    VARCHAR(32)  NOT NULL COMMENT '小写扩展名(不含点)',
  `content_type` VARCHAR(128) NOT NULL COMMENT '内容类型(服务端按文件头魔数判定,不取浏览器上报值)',
  `size_bytes`   BIGINT       NOT NULL COMMENT '大小(字节)',
  `sha256`       CHAR(64)     NOT NULL COMMENT '内容 SHA-256(小写十六进制)',
  `storage_type` VARCHAR(32)  NOT NULL DEFAULT 'local' COMMENT '存储类型:local 等',
  `storage_key`  VARCHAR(512) NOT NULL COMMENT '存储键:tenant/{租户ID}/{年}/{月}/{uuid}.{扩展名}',
  `biz_type`     VARCHAR(64)  NULL COMMENT '业务类型(如 avatar、contract),用于按用途归集附件',
  `biz_id`       VARCHAR(64)  NULL COMMENT '业务对象ID(字符串,兼容雪花ID与业务编码)',
  `remark`       VARCHAR(255) NULL COMMENT '备注',
  `created_by`   BIGINT       NULL COMMENT '创建人',
  `created_at`   DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  `updated_by`   BIGINT       NULL COMMENT '更新人',
  `updated_at`   DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间(UTC)',
  `deleted`      BIGINT       NOT NULL DEFAULT 0 COMMENT '逻辑删除:0=正常,删除时写入本行id',
  `version`      INT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_storage_key` (`storage_key`, `deleted`),
  KEY `idx_tenant_biz` (`tenant_id`, `biz_type`, `biz_id`),
  KEY `idx_tenant_created` (`tenant_id`, `created_at`),
  KEY `idx_tenant_sha` (`tenant_id`, `sha256`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='文件元数据';

-- 菜单:系统管理 > 文件管理
INSERT INTO `sys_menu` (`id`, `parent_id`, `name`, `type`, `permission`, `path`, `component`, `icon`, `sort`) VALUES
(1011, 1000, '文件管理', 2, 'system:file:list', '/system/files', 'system/file/index', 'FolderOpenOutlined', 11);

INSERT INTO `sys_menu` (`id`, `parent_id`, `name`, `type`, `permission`, `sort`) VALUES
(1911, 1011, '文件上传',     3, 'system:file:upload',   1),
(1912, 1011, '文件下载',     3, 'system:file:download', 2),
(1913, 1011, '修改文件信息', 3, 'system:file:update',   3),
(1914, 1011, '文件删除',     3, 'system:file:delete',   4);

-- 平台套餐与平台租户的内置角色:文件管理属于基础能力,平台侧默认可见
-- 普通租户需要在「租户套餐」里勾选本菜单后才会出现在其侧栏(与其他业务菜单一致)
INSERT INTO `sys_package_menu` (`package_id`, `menu_id`) VALUES
(1, 1011), (1, 1911), (1, 1912), (1, 1913), (1, 1914);

INSERT INTO `sys_role_menu` (`tenant_id`, `role_id`, `menu_id`) VALUES
(1, 1, 1011), (1, 1, 1911), (1, 1, 1912), (1, 1, 1913), (1, 1, 1914);
