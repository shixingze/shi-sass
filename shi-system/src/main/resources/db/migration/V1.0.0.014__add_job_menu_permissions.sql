-- 目的:定时任务管理的菜单与权限点,授予平台套餐与平台租户的内置角色
-- 说明:权限点以 system:job: 开头,属于平台专属功能,普通租户的套餐不能包含

INSERT INTO `sys_menu` (`id`, `parent_id`, `name`, `type`, `permission`, `path`, `component`, `icon`, `sort`) VALUES
(1010, 1000, '定时任务', 2, 'system:job:list', '/system/jobs', 'system/job/index', 'ScheduleOutlined', 10);

INSERT INTO `sys_menu` (`id`, `parent_id`, `name`, `type`, `permission`, `sort`) VALUES
(1901, 1010, '任务新增',     3, 'system:job:create', 1),
(1902, 1010, '任务修改',     3, 'system:job:update', 2),
(1903, 1010, '任务删除',     3, 'system:job:delete', 3),
(1904, 1010, '启用/停用任务', 3, 'system:job:status', 4),
(1905, 1010, '立即执行',     3, 'system:job:run',    5),
(1906, 1010, '查看执行日志', 3, 'system:job:log',    6);

INSERT INTO `sys_package_menu` (`package_id`, `menu_id`) VALUES
(1, 1010), (1, 1901), (1, 1902), (1, 1903), (1, 1904), (1, 1905), (1, 1906);

INSERT INTO `sys_role_menu` (`tenant_id`, `role_id`, `menu_id`) VALUES
(1, 1, 1010), (1, 1, 1901), (1, 1, 1902), (1, 1, 1903), (1, 1, 1904), (1, 1, 1905), (1, 1, 1906);
