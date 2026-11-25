-- 目的:审计记录支持扩展点补充的业务上下文(AuditEnricher)
-- 说明:context 只用于事后解释"当时是什么情况",不参与检索,因此不建索引。
-- 可重复执行:否

ALTER TABLE `sys_audit_log`
  ADD COLUMN `context` JSON NULL COMMENT '扩展点补充的上下文(JSON),不参与检索' AFTER `changes`;
