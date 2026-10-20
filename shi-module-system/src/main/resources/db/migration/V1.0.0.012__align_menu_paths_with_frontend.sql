-- 目的:菜单表成为前端路由与侧栏的唯一来源(动态菜单),种子菜单的路由路径与前端页面实际使用的地址对齐
-- 说明:009 的路径用了单数形式,而页面一直使用复数形式(/system/users ...),009 已执行过不能修改。
-- component 保持不变:前端按 component 查找页面组件(见 web/src/router/components.ts)

UPDATE `sys_menu` SET `path` = '/system/users'            WHERE `id` = 1001;
UPDATE `sys_menu` SET `path` = '/system/roles'            WHERE `id` = 1002;
UPDATE `sys_menu` SET `path` = '/system/depts'            WHERE `id` = 1003;
UPDATE `sys_menu` SET `path` = '/system/dicts'            WHERE `id` = 1004;
UPDATE `sys_menu` SET `path` = '/system/configs'          WHERE `id` = 1005;
UPDATE `sys_menu` SET `path` = '/system/menus'            WHERE `id` = 1006;
UPDATE `sys_menu` SET `path` = '/system/tenants'          WHERE `id` = 1007;
UPDATE `sys_menu` SET `path` = '/system/tenant-packages'  WHERE `id` = 1008;
-- 1009 /system/security-check 与页面一致,无需修改
UPDATE `sys_menu` SET `path` = '/audit/operate-logs'      WHERE `id` = 2001;
UPDATE `sys_menu` SET `path` = '/audit/login-logs'        WHERE `id` = 2002;
