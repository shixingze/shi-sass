import type { Component } from 'vue'

/**
 * 菜单的 component 字段 → 页面组件。菜单表(sys_menu)决定"有哪些页面、在什么路径、谁能看到",
 * 页面本身是前端代码,所以这里是两者之间唯一的对照表。
 *
 * 新增页面:在 views/ 里加组件,在这里登记一个键(与菜单的 component 一致),
 * 再由平台管理员在菜单管理里新增指向它的菜单。菜单指向了这里没有登记的组件时,该菜单既不进侧栏也没有路由
 * (例如后端先发布了菜单、前端还没上线对应页面)。
 */
export const viewComponents: Record<string, () => Promise<{ default: Component }>> = {
  'system/user/index': () => import('@/views/UserListView.vue'),
  'system/role/index': () => import('@/views/RoleListView.vue'),
  'system/dept/index': () => import('@/views/DeptListView.vue'),
  'system/dict/index': () => import('@/views/DictListView.vue'),
  'system/config/index': () => import('@/views/ConfigListView.vue'),
  'system/menu/index': () => import('@/views/MenuListView.vue'),
  'system/tenant/index': () => import('@/views/TenantListView.vue'),
  'system/tenant-package/index': () => import('@/views/TenantPackageListView.vue'),
  'system/security-check/index': () => import('@/views/SecurityCheckView.vue'),
  'audit/operate-log/index': () => import('@/views/OperateLogView.vue'),
  'audit/login-log/index': () => import('@/views/LoginLogView.vue'),
}
