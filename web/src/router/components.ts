import type { Component } from 'vue'

/**
 * 菜单的 component 字段就是页面文件在 `src/views/` 下的真实相对路径(去掉 `.vue`):
 *
 *   component = system/user/index  →  src/views/system/user/index.vue
 *
 * 约定:
 * - 业务页面放 `src/views/<模块>/<页面>/index.vue`,目录名与菜单里填的 component 一致;
 * - 应用自带页面(登录、改密、概览、403/404)在 `src/views/` 根下,由 router/index.ts 静态注册,不走这张表。
 *
 * 用 `import.meta.glob` 在构建期收集 views 下所有页面(每个页面仍是独立 chunk),
 * 所以路径拼错的表现是"菜单不进侧栏、也没有路由",而不是运行时白屏。
 * component 来自数据库,这里还要挡住 `..`、绝对路径这类越权取值。
 */
type ViewLoader = () => Promise<{ default: Component }>

const modules = import.meta.glob('../views/**/*.vue')

/** 路径 → loader。key 形如 system/user/index。 */
const views = new Map<string, ViewLoader>()
for (const [path, loader] of Object.entries(modules)) {
  const key = path.replace(/^\.\.\/views\//, '').replace(/\.vue$/, '')
  views.set(key, loader as ViewLoader)
}

/** 把菜单里的 component 规范化成查找用的键;不合法返回 null。 */
export function normalizeViewPath(component: string): string | null {
  const key = component.trim().replace(/\\/g, '/').replace(/^\/+/, '').replace(/\.vue$/i, '')
  if (!key || key.split('/').some((part) => part === '' || part === '.' || part === '..')) return null
  return key
}

/** 取页面组件的懒加载函数;找不到对应文件时返回 undefined(菜单会被当作不可路由)。 */
export function resolveView(component: string): ViewLoader | undefined {
  const key = normalizeViewPath(component)
  return key ? views.get(key) : undefined
}

/** 菜单里的 component 是否有对应页面文件。 */
export function hasView(component: string): boolean {
  return resolveView(component) !== undefined
}

/** 已收集到的页面路径(排查"为什么菜单不显示"时用得上)。 */
export function viewPaths(): string[] {
  return [...views.keys()].sort()
}
