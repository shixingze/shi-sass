-- 目的:平台管理员重置租户管理员密码的独立权限点(租户管理下的按钮),并授予平台套餐与平台租户的内置角色
-- 说明:009 已在既有环境执行过,不能修改,所以用新的迁移追加。
-- 该权限点以 system:tenant: 开头,属于平台专属功能,普通租户的套餐不能包含

INSERT INTO `sys_menu` (`id`, `parent_id`, `name`, `type`, `permission`, `sort`) VALUES
(1704, 1007, '重置租户管理员密码', 3, 'system:tenant:reset-admin-password', 4);

INSERT INTO `sys_package_menu` (`package_id`, `menu_id`) VALUES (1, 1704);

INSERT INTO `sys_role_menu` (`tenant_id`, `role_id`, `menu_id`) VALUES (1, 1, 1704);
