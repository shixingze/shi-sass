-- 目的:移除「安全体检」菜单与权限点
-- 背景:该能力已从核心移除(不再有 SecurityCheckController / 检查项),菜单与权限点一并清掉。
-- 处理方式:先清绑定关系,再按逻辑删除约定把 deleted 置为本行 id,保留历史行便于追溯。

-- 1) 清理角色-菜单与套餐-菜单绑定(无逻辑删除列,直接删)
DELETE FROM `sys_role_menu` WHERE `menu_id` = 1009;
DELETE FROM `sys_package_menu` WHERE `menu_id` = 1009;

-- 2) 逻辑删除菜单本身
UPDATE `sys_menu`
SET `deleted` = `id`,
    `status`  = 1
WHERE `id` = 1009
  AND `deleted` = 0;
