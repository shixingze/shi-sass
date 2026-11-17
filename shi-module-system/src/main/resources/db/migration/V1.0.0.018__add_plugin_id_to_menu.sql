-- 目的:菜单归属——记录这条菜单/权限点是谁贡献的(核心 or 某个插件)
--
-- 为什么需要它:插件卸载是"删掉 jar",但菜单是数据、不会跟着消失。要让已卸载插件的入口
-- 自动从侧栏与权限里消失(重新装上又自动回来),核心必须能回答"这条菜单属于哪个插件"。
--
-- 设计取舍:不在启动时改 sys_menu.status / visible 来做"隐藏"。
-- 那样会把管理员手工停用的菜单一起覆盖掉,还得写"恢复"逻辑。
-- 这里只记录归属,是否可见在**读取时**根据"当前装了哪些插件"判断,因此:
--   - 卸载 → 读出来的菜单自然少几条,无需任何补偿 SQL;
--   - 重装 → 下一次读取就恢复,status 与 visible 全程没被碰过。

ALTER TABLE `sys_menu`
  ADD COLUMN `plugin_id` VARCHAR(64) NULL COMMENT '贡献该菜单的插件标识;核心菜单为 NULL' AFTER `component`;

-- 权限加载时要按归属筛掉已关闭插件的权限点,给它一个索引(BaseMapper 的 deleted 条件走主键过滤,这里只加速 plugin_id)
CREATE INDEX `idx_plugin` ON `sys_menu` (`plugin_id`);
