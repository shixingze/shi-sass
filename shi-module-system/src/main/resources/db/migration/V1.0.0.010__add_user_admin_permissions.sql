-- 目的:用户管理的细分权限点(启停、分配角色、强制下线),并授予平台套餐与平台租户的内置角色
-- 说明:009 已在既有环境执行过,不能修改,所以用新的迁移追加

INSERT INTO `sys_menu` (`id`, `parent_id`, `name`, `type`, `permission`, `sort`) VALUES
(1105, 1001, '启用/停用用户', 3, 'system:user:status',        5),
(1106, 1001, '分配角色',     3, 'system:user:assign-role',    6),
(1107, 1001, '强制下线',     3, 'system:user:force-logout',   7);

INSERT INTO `sys_package_menu` (`package_id`, `menu_id`) VALUES (1, 1105), (1, 1106), (1, 1107);

INSERT INTO `sys_role_menu` (`tenant_id`, `role_id`, `menu_id`) VALUES (1, 1, 1105), (1, 1, 1106), (1, 1, 1107);
