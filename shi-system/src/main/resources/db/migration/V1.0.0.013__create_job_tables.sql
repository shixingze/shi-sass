-- 目的:定时任务管理。任务与执行日志都是全局表(由平台统一管理,不隔离租户)
-- 任务只能引用代码里注册的处理器(handler),不保存任意类名或方法

CREATE TABLE IF NOT EXISTS `sys_job` (
  `id`                  BIGINT        NOT NULL COMMENT '主键',
  `name`                VARCHAR(100)  NOT NULL COMMENT '任务名称',
  `handler`             VARCHAR(100)  NOT NULL COMMENT '处理器名称(代码中注册的 JobHandler),创建后不可修改',
  `params`              VARCHAR(1000) NULL COMMENT '任务参数(原始文本,由处理器解释)',
  `cron_expression`     VARCHAR(64)   NOT NULL COMMENT 'cron 表达式(6 位:秒 分 时 日 月 周),按 shi.job.timezone 解释',
  `status`              TINYINT       NOT NULL DEFAULT 0 COMMENT '状态:0启用 1停用',
  `lock_at_most_seconds` INT          NOT NULL DEFAULT 300 COMMENT '分布式锁最长持有秒数(节点宕机时的兜底),须大于任务最长正常耗时',
  `builtin`             TINYINT       NOT NULL DEFAULT 0 COMMENT '是否内置:0否 1是,内置任务不可删除',
  `remark`              VARCHAR(255)  NULL COMMENT '备注',
  `last_run_at`         DATETIME(3)   NULL COMMENT '最近一次开始执行时间(UTC)',
  `last_status`         TINYINT       NULL COMMENT '最近一次执行结果:1成功 2失败',
  `last_duration_ms`    INT           NULL COMMENT '最近一次执行耗时(毫秒)',
  `created_by`          BIGINT        NULL COMMENT '创建人',
  `created_at`          DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  `updated_by`          BIGINT        NULL COMMENT '更新人',
  `updated_at`          DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间(UTC)',
  `deleted`             BIGINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除:0=正常,删除时写入本行id',
  `version`             INT           NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_name` (`name`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='定时任务';

CREATE TABLE IF NOT EXISTS `sys_job_log` (
  `id`           BIGINT        NOT NULL COMMENT '主键',
  `job_id`       BIGINT        NOT NULL COMMENT '任务ID',
  `job_name`     VARCHAR(100)  NOT NULL COMMENT '任务名称(冗余,任务被删除或改名后仍可追溯)',
  `handler`      VARCHAR(100)  NOT NULL COMMENT '处理器名称',
  `trigger_type` TINYINT       NOT NULL COMMENT '触发方式:1定时 2手动',
  `status`       TINYINT       NOT NULL COMMENT '执行结果:0运行中 1成功 2失败',
  `started_at`   DATETIME(3)   NOT NULL COMMENT '开始时间(UTC)',
  `finished_at`  DATETIME(3)   NULL COMMENT '结束时间(UTC)',
  `duration_ms`  INT           NULL COMMENT '耗时(毫秒)',
  `message`      VARCHAR(1000) NULL COMMENT '失败原因',
  `node`         VARCHAR(100)  NULL COMMENT '执行节点(主机名)',
  `triggered_by` BIGINT        NULL COMMENT '手动触发人ID',
  `created_by`   BIGINT        NULL COMMENT '创建人',
  `created_at`   DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  `updated_by`   BIGINT        NULL COMMENT '更新人',
  `updated_at`   DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间(UTC)',
  `deleted`      BIGINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除(日志按保留期物理清理,不使用)',
  `version`      INT           NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (`id`),
  KEY `idx_job_time` (`job_id`, `started_at`),
  KEY `idx_started` (`started_at`),
  KEY `idx_status_started` (`status`, `started_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='定时任务执行日志(按保留期清理)';

-- 内置任务:ID 固定,代码和测试按处理器名称引用
INSERT INTO `sys_job` (`id`, `name`, `handler`, `params`, `cron_expression`, `status`, `lock_at_most_seconds`, `builtin`, `remark`) VALUES
(1, '租户到期扫描', 'tenant.expiry-sweep', NULL,  '0 * * * * *',  0, 300, 1, '租户到期后使其在线会话失效;每分钟一次'),
(2, '任务日志清理', 'job.log-cleanup',     NULL,  '0 30 3 * * *', 0, 600, 1, '清理超过保留期的执行日志,并结束已中断的运行记录;参数为保留天数,默认 30');
