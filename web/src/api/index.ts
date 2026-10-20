import { createApiClient } from './client'

export * from './client'
export * from './types'

/**
 * 会话失效、权限被服务端重载时的回调。API 客户端是模块级单例,而回调需要用到路由和 store,
 * 所以在应用启动时(见 app.ts)再赋值,避免模块间循环依赖。
 */
export const apiHooks: { onUnauthorized?: () => void; onPermissionRefreshed?: () => void } = {}

export const api = createApiClient({
  onUnauthorized: () => apiHooks.onUnauthorized?.(),
  onPermissionRefreshed: () => apiHooks.onPermissionRefreshed?.(),
})
