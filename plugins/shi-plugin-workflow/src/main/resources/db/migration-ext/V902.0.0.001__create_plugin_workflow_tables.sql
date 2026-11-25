-- 工作流插件的表(全部带 tenant_id,由框架强制隔离)
--
-- 版本号约定:插件与核心扩展脚本共用 flyway_schema_history_ext,首段是插件版本块。
-- demo 占 901,本插件占用 902;其它业务插件请申请自己的块,不要复用。
--
-- 本脚本只建插件自己的表:菜单与权限点由 PluginMenuContributor 声明,
-- 这里一旦出现 sys_ 表,启动时会被 ExtMigrationLinter 拒绝。

CREATE TABLE IF NOT EXISTS `plugin_wf_definition` (
  `id`                BIGINT       NOT NULL COMMENT '主键',
  `tenant_id`         BIGINT       NOT NULL COMMENT '租户ID',
  `def_key`           VARCHAR(64)  NOT NULL COMMENT '流程业务键',
  `name`              VARCHAR(128) NOT NULL COMMENT '流程名称',
  `category`          VARCHAR(64)  NULL COMMENT '分类',
  `status`            TINYINT      NOT NULL DEFAULT 0 COMMENT '0未发布 1已发布',
  `remark`            VARCHAR(255) NULL COMMENT '备注',
  `latest_version`    INT          NOT NULL DEFAULT 0 COMMENT '最大版本号',
  `published_version` INT          NULL COMMENT '当前生效版本号',
  `created_by`        BIGINT       NULL COMMENT '创建人',
  `created_at`        DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  `updated_by`        BIGINT       NULL COMMENT '更新人',
  `updated_at`        DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间(UTC)',
  `deleted`           BIGINT       NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  `version`           INT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_def_key` (`tenant_id`, `def_key`, `deleted`),
  KEY `idx_tenant_name` (`tenant_id`, `name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='流程定义';

CREATE TABLE IF NOT EXISTS `plugin_wf_version` (
  `id`            BIGINT       NOT NULL COMMENT '主键',
  `tenant_id`     BIGINT       NOT NULL COMMENT '租户ID',
  `definition_id` BIGINT       NOT NULL COMMENT '流程定义ID',
  `def_version`   INT          NOT NULL COMMENT '流程版本号(不是乐观锁)',
  `status`        TINYINT      NOT NULL DEFAULT 0 COMMENT '0草稿 1已发布',
  `flow_json`     LONGTEXT     NOT NULL COMMENT '流程契约JSON',
  `published_at`  DATETIME(3)  NULL COMMENT '发布时间(UTC)',
  `published_by`  BIGINT       NULL COMMENT '发布人',
  `remark`        VARCHAR(255) NULL COMMENT '备注',
  `created_by`    BIGINT       NULL COMMENT '创建人',
  `created_at`    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  `updated_by`    BIGINT       NULL COMMENT '更新人',
  `updated_at`    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间(UTC)',
  `deleted`       BIGINT       NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  `version`       INT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_def_ver` (`tenant_id`, `definition_id`, `def_version`, `deleted`),
  KEY `idx_tenant_def_status` (`tenant_id`, `definition_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='流程版本快照';

CREATE TABLE IF NOT EXISTS `plugin_wf_instance` (
  `id`             BIGINT       NOT NULL COMMENT '主键',
  `tenant_id`      BIGINT       NOT NULL COMMENT '租户ID',
  `definition_id`  BIGINT       NOT NULL COMMENT '流程定义ID',
  `def_key`        VARCHAR(64)  NOT NULL COMMENT '流程业务键',
  `def_name`       VARCHAR(128) NOT NULL COMMENT '流程名称快照',
  `def_version`    INT          NOT NULL COMMENT '启动时的版本号',
  `business_key`   VARCHAR(128) NULL COMMENT '业务单号',
  `biz_type`       VARCHAR(64)  NULL COMMENT '业务类型',
  `biz_id`         VARCHAR(128) NULL COMMENT '业务主键',
  `status`         VARCHAR(16)  NOT NULL COMMENT 'RUNNING/COMPLETED/REJECTED/WITHDRAWN/TERMINATED',
  `variables_json` LONGTEXT     NULL COMMENT '流程变量JSON',
  `starter_id`     BIGINT       NULL COMMENT '发起人',
  `starter_name`   VARCHAR(128) NULL COMMENT '发起人姓名',
  `started_at`     DATETIME(3)  NOT NULL COMMENT '发起时间(UTC)',
  `ended_at`       DATETIME(3)  NULL COMMENT '结束时间(UTC)',
  `current_nodes`  VARCHAR(512) NULL COMMENT '当前节点(逗号分隔,仅展示)',
  `created_by`     BIGINT       NULL COMMENT '创建人',
  `created_at`     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  `updated_by`     BIGINT       NULL COMMENT '更新人',
  `updated_at`     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间(UTC)',
  `deleted`        BIGINT       NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  `version`        INT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (`id`),
  KEY `idx_tenant_biz` (`tenant_id`, `biz_type`, `biz_id`),
  KEY `idx_tenant_business_key` (`tenant_id`, `business_key`),
  KEY `idx_tenant_status` (`tenant_id`, `status`, `started_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='流程实例';

CREATE TABLE IF NOT EXISTS `plugin_wf_token` (
  `id`              BIGINT      NOT NULL COMMENT '主键',
  `tenant_id`       BIGINT      NOT NULL COMMENT '租户ID',
  `instance_id`     BIGINT      NOT NULL COMMENT '流程实例ID',
  `node_id`         VARCHAR(64) NOT NULL COMMENT '当前节点',
  `status`          VARCHAR(16) NOT NULL COMMENT 'ACTIVE/WAITING/COMPLETED/CANCELLED',
  `parent_token_id` BIGINT      NULL COMMENT '分叉来源令牌',
  `arrived_at`      DATETIME(3) NOT NULL COMMENT '到达时间(UTC)',
  `created_by`      BIGINT      NULL COMMENT '创建人',
  `created_at`      DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  `updated_by`      BIGINT      NULL COMMENT '更新人',
  `updated_at`      DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间(UTC)',
  `deleted`         BIGINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  `version`         INT         NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (`id`),
  KEY `idx_tenant_instance_status` (`tenant_id`, `instance_id`, `status`),
  KEY `idx_tenant_instance_node` (`tenant_id`, `instance_id`, `node_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='执行令牌';

CREATE TABLE IF NOT EXISTS `plugin_wf_task` (
  `id`             BIGINT       NOT NULL COMMENT '主键',
  `tenant_id`      BIGINT       NOT NULL COMMENT '租户ID',
  `instance_id`    BIGINT       NOT NULL COMMENT '流程实例ID',
  `token_id`       BIGINT       NOT NULL COMMENT '对应令牌',
  `node_id`        VARCHAR(64)  NOT NULL COMMENT '节点ID',
  `node_name`      VARCHAR(128) NOT NULL COMMENT '节点名称',
  `task_name`      VARCHAR(128) NOT NULL COMMENT '任务标题',
  `assignee_id`    BIGINT       NULL COMMENT '指定办理人',
  `assignee_name`  VARCHAR(128) NULL COMMENT '办理人展示名',
  `assignee_expr`  VARCHAR(128) NULL COMMENT '办理人表达式',
  `form_key`       VARCHAR(64)  NULL COMMENT '业务表单标识',
  `due_at`         DATETIME(3)  NULL COMMENT '超时时间(UTC)',
  `status`         VARCHAR(16)  NOT NULL COMMENT 'PENDING/COMPLETED/REJECTED/CANCELLED',
  `outcome`        VARCHAR(16)  NULL COMMENT 'APPROVE/REJECT',
  `claimed_at`     DATETIME(3)  NULL COMMENT '领取时间(UTC)',
  `completed_at`   DATETIME(3)  NULL COMMENT '完成时间(UTC)',
  `completed_by`   BIGINT       NULL COMMENT '完成人',
  `completed_name` VARCHAR(128) NULL COMMENT '完成人姓名',
  `comment_text`   VARCHAR(512) NULL COMMENT '办理意见',
  `created_by`     BIGINT       NULL COMMENT '创建人',
  `created_at`     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  `updated_by`     BIGINT       NULL COMMENT '更新人',
  `updated_at`     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间(UTC)',
  `deleted`        BIGINT       NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  `version`        INT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (`id`),
  KEY `idx_tenant_instance_status` (`tenant_id`, `instance_id`, `status`),
  KEY `idx_tenant_assignee_status` (`tenant_id`, `assignee_id`, `status`, `created_at`),
  KEY `idx_tenant_node` (`tenant_id`, `node_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='人工待办任务';

CREATE TABLE IF NOT EXISTS `plugin_wf_operation` (
  `id`            BIGINT       NOT NULL COMMENT '主键',
  `tenant_id`     BIGINT       NOT NULL COMMENT '租户ID',
  `instance_id`   BIGINT       NOT NULL COMMENT '流程实例ID',
  `task_id`       BIGINT       NULL COMMENT '任务ID',
  `node_id`       VARCHAR(64)  NULL COMMENT '节点ID',
  `node_name`     VARCHAR(128) NULL COMMENT '节点名称',
  `action`        VARCHAR(16)  NOT NULL COMMENT 'START/ENTER/APPROVE/REJECT/WITHDRAW/COMPLETE/CANCEL',
  `operator_id`   BIGINT       NULL COMMENT '操作人',
  `operator_name` VARCHAR(128) NULL COMMENT '操作人姓名',
  `comment_text`  VARCHAR(512) NULL COMMENT '意见',
  `detail_json`   LONGTEXT     NULL COMMENT '载荷JSON',
  `created_at`    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  PRIMARY KEY (`id`),
  KEY `idx_tenant_instance` (`tenant_id`, `instance_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='流程流转记录(只追加)';

CREATE TABLE IF NOT EXISTS `plugin_wf_binding` (
  `id`          BIGINT      NOT NULL COMMENT '主键',
  `tenant_id`   BIGINT      NOT NULL COMMENT '租户ID',
  `biz_type`    VARCHAR(64) NOT NULL COMMENT '业务类型',
  `biz_id`      VARCHAR(128) NOT NULL COMMENT '业务主键',
  `instance_id` BIGINT      NOT NULL COMMENT '流程实例ID',
  `biz_status`  VARCHAR(16) NOT NULL COMMENT '业务侧流程状态镜像',
  `created_by`  BIGINT      NULL COMMENT '创建人',
  `created_at`  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  `updated_by`  BIGINT      NULL COMMENT '更新人',
  `updated_at`  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间(UTC)',
  `deleted`     BIGINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  `version`     INT         NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tenant_biz` (`tenant_id`, `biz_type`, `biz_id`, `deleted`),
  KEY `idx_tenant_instance` (`tenant_id`, `instance_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='业务-流程绑定';

CREATE TABLE IF NOT EXISTS `plugin_wf_demo_leave` (
  `id`             BIGINT       NOT NULL COMMENT '主键',
  `tenant_id`      BIGINT       NOT NULL COMMENT '租户ID',
  `title`          VARCHAR(128) NOT NULL COMMENT '请假事由标题',
  `days`           INT          NOT NULL DEFAULT 1 COMMENT '请假天数',
  `reason`         VARCHAR(255) NULL COMMENT '说明',
  `status`         TINYINT      NOT NULL DEFAULT 1 COMMENT '1审批中 2已通过 3已驳回 4已撤回',
  `applicant_id`   BIGINT       NULL COMMENT '申请人',
  `applicant_name` VARCHAR(128) NULL COMMENT '申请人姓名',
  `created_by`     BIGINT       NULL COMMENT '创建人',
  `created_at`     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  `updated_by`     BIGINT       NULL COMMENT '更新人',
  `updated_at`     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间(UTC)',
  `deleted`        BIGINT       NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  `version`        INT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (`id`),
  KEY `idx_tenant_status` (`tenant_id`, `status`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='请假单(业务绑定演示)';
