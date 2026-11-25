-- 目的:审计日志与登录日志(租户表,只追加)
-- 登录时租户编码无法解析的失败记录,tenant_id 记为 0

CREATE TABLE IF NOT EXISTS `sys_audit_log` (
  `id`            BIGINT       NOT NULL COMMENT '主键',
  `tenant_id`     BIGINT       NOT NULL COMMENT '租户ID',
  `actor_type`    TINYINT      NOT NULL DEFAULT 1 COMMENT '执行者类型:1用户 2系统任务 3AI代理(预留)',
  `user_id`       BIGINT       NULL COMMENT '执行者ID(用户ID;系统任务为空)',
  `username`      VARCHAR(64)  NULL COMMENT '执行者登录名(冗余,防用户被删后无法追溯)',
  `on_behalf_of`  BIGINT       NULL COMMENT '被代表的用户ID(视角预览、跨租户切换、委托执行时填写)',
  `module`        VARCHAR(64)  NOT NULL COMMENT '模块',
  `action`        VARCHAR(128) NOT NULL COMMENT '操作描述',
  `op_type`       TINYINT      NOT NULL DEFAULT 4 COMMENT '操作类型:1新增 2修改 3删除 4其他',
  `biz_type`      VARCHAR(64)  NULL COMMENT '业务对象类型',
  `biz_id`        VARCHAR(64)  NULL COMMENT '业务对象ID',
  `http_method`   VARCHAR(10)  NULL COMMENT 'HTTP方法',
  `request_uri`   VARCHAR(255) NULL COMMENT '请求路径',
  `request_params` JSON        NULL COMMENT '请求摘要(已脱敏)',
  `changes`       JSON         NULL COMMENT '字段级变更 [{"field","label","old","new","level"}];RESTRICTED字段不记录原值,仅标记已变更',
  `client_ip`     VARCHAR(45)  NULL COMMENT '客户端IP',
  `user_agent`    VARCHAR(255) NULL COMMENT 'User-Agent',
  `trace_id`      VARCHAR(64)  NULL COMMENT '链路ID',
  `result_code`   INT          NOT NULL DEFAULT 0 COMMENT '结果码,0成功',
  `error_message` VARCHAR(500) NULL COMMENT '错误信息',
  `duration_ms`   INT          NULL COMMENT '耗时(毫秒)',
  `created_at`    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  PRIMARY KEY (`id`),
  KEY `idx_tenant_time` (`tenant_id`, `created_at`),
  KEY `idx_tenant_user_time` (`tenant_id`, `user_id`, `created_at`),
  KEY `idx_tenant_biz` (`tenant_id`, `biz_type`, `biz_id`),
  KEY `idx_trace` (`trace_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='审计日志(只追加)';

CREATE TABLE IF NOT EXISTS `sys_login_log` (
  `id`          BIGINT      NOT NULL COMMENT '主键',
  `tenant_id`   BIGINT      NOT NULL DEFAULT 0 COMMENT '租户ID,无法解析时为0',
  `user_id`     BIGINT      NULL COMMENT '用户ID,账号不存在时为空',
  `username`    VARCHAR(64) NOT NULL COMMENT '尝试登录的用户名',
  `success`     TINYINT     NOT NULL COMMENT '是否成功:0否 1是',
  `fail_reason` VARCHAR(64) NULL COMMENT '失败原因编码',
  `client_ip`   VARCHAR(45) NULL COMMENT '客户端IP',
  `user_agent`  VARCHAR(255) NULL COMMENT 'User-Agent',
  `trace_id`    VARCHAR(64) NULL COMMENT '链路ID',
  `created_at`  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间(UTC)',
  PRIMARY KEY (`id`),
  KEY `idx_tenant_time` (`tenant_id`, `created_at`),
  KEY `idx_tenant_user` (`tenant_id`, `user_id`),
  KEY `idx_ip_time` (`client_ip`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='登录日志(只追加)';

-- 只追加:单语句触发器,无需 DELIMITER
DROP TRIGGER IF EXISTS `trg_audit_log_no_update`;
CREATE TRIGGER `trg_audit_log_no_update` BEFORE UPDATE ON `sys_audit_log`
  FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'sys_audit_log is append-only';

DROP TRIGGER IF EXISTS `trg_audit_log_no_delete`;
CREATE TRIGGER `trg_audit_log_no_delete` BEFORE DELETE ON `sys_audit_log`
  FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'sys_audit_log is append-only';

DROP TRIGGER IF EXISTS `trg_login_log_no_update`;
CREATE TRIGGER `trg_login_log_no_update` BEFORE UPDATE ON `sys_login_log`
  FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'sys_login_log is append-only';

DROP TRIGGER IF EXISTS `trg_login_log_no_delete`;
CREATE TRIGGER `trg_login_log_no_delete` BEFORE DELETE ON `sys_login_log`
  FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'sys_login_log is append-only';
