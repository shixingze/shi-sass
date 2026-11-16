-- 目的:租户过期扫描(sys_tenant.expire_at)走索引
-- 背景:TenantExpirySweeper 与登录时的租户可用性判断都会按 expire_at 过滤;
--       V1.0.0.001 只建了列,没有索引,租户量大时是全表扫描。
-- 可重复执行:否(MySQL 8.0 不支持 CREATE INDEX IF NOT EXISTS;重复执行会报 1061,由 Flyway 保证只跑一次)

ALTER TABLE `sys_tenant`
  ADD KEY `idx_expire_at` (`expire_at`);
