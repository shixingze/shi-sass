-- 目的:平台租户、内置套餐、根部门、内置角色、菜单权限点、基础字典
-- 注意:不创建任何用户。管理员由应用首次启动时通过环境变量或随机密码创建
-- 约定:种子数据使用 < 10000 的固定ID(雪花ID远大于此,不会冲突)

-- 1) 套餐与平台租户
INSERT INTO `sys_tenant_package` (`id`, `name`, `status`, `remark`)
VALUES (1, '平台内置套餐', 0, '包含全部菜单与权限点,仅平台租户使用');

INSERT INTO `sys_tenant` (`id`, `code`, `name`, `package_id`, `status`, `remark`)
VALUES (1, 'platform', '平台', 1, 0, '平台租户,id固定为1');

-- 2) 平台租户的根部门
INSERT INTO `sys_dept` (`id`, `tenant_id`, `parent_id`, `ancestors`, `name`, `sort`, `status`)
VALUES (100, 1, 0, ',', '平台总部', 0, 0);

-- 3) 菜单与权限点
--    type: 1目录 2菜单 3按钮
INSERT INTO `sys_menu` (`id`, `parent_id`, `name`, `type`, `permission`, `path`, `component`, `icon`, `sort`) VALUES
-- 目录
(1000, 0,    '系统管理',   1, NULL,                       '/system',                  NULL,                       'setting',  10),
(2000, 0,    '审计中心',   1, NULL,                       '/audit',                   NULL,                       'audit',    20),
-- 系统管理 > 菜单
(1001, 1000, '用户管理',   2, 'system:user:list',         '/system/user',             'system/user/index',        'user',     1),
(1002, 1000, '角色管理',   2, 'system:role:list',         '/system/role',             'system/role/index',        'team',     2),
(1003, 1000, '部门管理',   2, 'system:dept:list',         '/system/dept',             'system/dept/index',        'apartment',3),
(1004, 1000, '字典管理',   2, 'system:dict:list',         '/system/dict',             'system/dict/index',        'book',     4),
(1005, 1000, '参数配置',   2, 'system:config:list',       '/system/config',           'system/config/index',      'tool',     5),
(1006, 1000, '菜单管理',   2, 'system:menu:list',         '/system/menu',             'system/menu/index',        'menu',     6),
(1007, 1000, '租户管理',   2, 'system:tenant:list',       '/system/tenant',           'system/tenant/index',      'cluster',  7),
(1008, 1000, '租户套餐',   2, 'system:tenant-package:list','/system/tenant-package',  'system/tenant-package/index','gift',   8),
(1009, 1000, '安全体检',   2, 'system:security-check:view','/system/security-check', 'system/security-check/index','safety', 9),
-- 审计中心 > 菜单
(2001, 2000, '操作日志',   2, 'audit:operate-log:list',   '/audit/operate-log',       'audit/operate-log/index',  'file-text',1),
(2002, 2000, '登录日志',   2, 'audit:login-log:list',     '/audit/login-log',         'audit/login-log/index',    'login',    2);

-- 按钮权限点
INSERT INTO `sys_menu` (`id`, `parent_id`, `name`, `type`, `permission`, `sort`) VALUES
(1101, 1001, '用户新增',   3, 'system:user:create',           1),
(1102, 1001, '用户修改',   3, 'system:user:update',           2),
(1103, 1001, '用户删除',   3, 'system:user:delete',           3),
(1104, 1001, '重置密码',   3, 'system:user:reset-password',   4),
(1201, 1002, '角色新增',   3, 'system:role:create',           1),
(1202, 1002, '角色修改',   3, 'system:role:update',           2),
(1203, 1002, '角色删除',   3, 'system:role:delete',           3),
(1204, 1002, '分配权限',   3, 'system:role:assign-menu',      4),
(1301, 1003, '部门新增',   3, 'system:dept:create',           1),
(1302, 1003, '部门修改',   3, 'system:dept:update',           2),
(1303, 1003, '部门删除',   3, 'system:dept:delete',           3),
(1401, 1004, '字典新增',   3, 'system:dict:create',           1),
(1402, 1004, '字典修改',   3, 'system:dict:update',           2),
(1403, 1004, '字典删除',   3, 'system:dict:delete',           3),
(1501, 1005, '参数新增',   3, 'system:config:create',         1),
(1502, 1005, '参数修改',   3, 'system:config:update',         2),
(1503, 1005, '参数删除',   3, 'system:config:delete',         3),
(1601, 1006, '菜单新增',   3, 'system:menu:create',           1),
(1602, 1006, '菜单修改',   3, 'system:menu:update',           2),
(1603, 1006, '菜单删除',   3, 'system:menu:delete',           3),
(1701, 1007, '租户新增',   3, 'system:tenant:create',         1),
(1702, 1007, '租户修改',   3, 'system:tenant:update',         2),
(1703, 1007, '租户删除',   3, 'system:tenant:delete',         3),
(1801, 1008, '套餐新增',   3, 'system:tenant-package:create', 1),
(1802, 1008, '套餐修改',   3, 'system:tenant-package:update', 2),
(1803, 1008, '套餐删除',   3, 'system:tenant-package:delete', 3),
-- data:unmask 是全局权限点(数据分级:查看 RESTRICTED 字段明文,每次使用都写审计),为便于授权暂挂在操作日志菜单下
(2101, 2001, '查看变更历史', 3, 'audit:history:view',         1),
(2102, 2001, '查看明文(数据分级)', 3, 'data:unmask',          2);

-- 4) 平台套餐包含全部菜单;普通租户套餐在运行时由平台管理员创建,
--    不应包含 1006(菜单管理)、1007(租户管理)、1008(租户套餐)、1009(安全体检) 及其按钮 16xx/17xx/18xx
INSERT INTO `sys_package_menu` (`package_id`, `menu_id`)
SELECT 1, `id` FROM `sys_menu` WHERE `deleted` = 0;

-- 5) 平台租户的内置角色(租户管理员,全部数据范围)
INSERT INTO `sys_role` (`id`, `tenant_id`, `code`, `name`, `type`, `data_scope`, `sort`, `status`, `remark`)
VALUES (1, 1, 'tenant_admin', '租户管理员', 1, 1, 0, 0, '内置角色,不可删除');

INSERT INTO `sys_role_menu` (`tenant_id`, `role_id`, `menu_id`)
SELECT 1, 1, `id` FROM `sys_menu` WHERE `deleted` = 0;

-- 6) 基础字典
INSERT INTO `sys_dict_type` (`id`, `type`, `name`, `remark`) VALUES
(1, 'sys_common_status', '通用状态', '0启用 1停用'),
(2, 'sys_data_scope',    '数据范围', '角色数据权限范围');

INSERT INTO `sys_dict_data` (`id`, `dict_type`, `label`, `value`, `sort`, `color`) VALUES
(1,  'sys_common_status', '启用', '0', 1, 'success'),
(2,  'sys_common_status', '停用', '1', 2, 'default'),
(11, 'sys_data_scope',    '全部数据',       '1', 1, NULL),
(12, 'sys_data_scope',    '本部门及以下',   '2', 2, NULL),
(13, 'sys_data_scope',    '仅本部门',       '3', 3, NULL),
(14, 'sys_data_scope',    '仅本人',         '4', 4, NULL),
(15, 'sys_data_scope',    '自定义部门',     '5', 5, NULL);
