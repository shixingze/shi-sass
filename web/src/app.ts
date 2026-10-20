import { apiHooks } from '@/api'
import { createPermissionDirective } from '@/directives/permission'
import { createAppRouter } from '@/router'
import { syncMenuRoutes } from '@/router/menu-routes'
import { useAuthStore } from '@/stores/auth'
import { message } from 'ant-design-vue'
import { createPinia } from 'pinia'
import { createApp } from 'vue'
import type { RouterHistory } from 'vue-router'
import App from './App.vue'

/** 创建应用实例(main.ts 挂载;测试传入内存路由历史)。 */
export function setupApp(history?: RouterHistory) {
  const pinia = createPinia()
  const router = createAppRouter(history)
  const auth = useAuthStore(pinia)

  // 会话在服务端失效(过期、被踢下线、改密后其他会话失效):清空本地状态并回到登录页
  apiHooks.onUnauthorized = () => {
    auth.clear()
    const current = router.currentRoute.value
    if (!current.meta.public) {
      void router.replace({ path: '/login', query: { redirect: current.fullPath } })
    }
  }

  // 服务端因角色/套餐变更重载了权限:刷新菜单与按钮;若当前页面已无权访问,送到 403
  apiHooks.onPermissionRefreshed = () => {
    const before = [...auth.permissions].sort().join(',')
    void auth.refreshPermissions().then(() => {
      // 导航树随权限一起刷新:路由表立即同步,新授权的页面不必等到下一次导航才可用
      syncMenuRoutes(router, auth.me?.menus ?? [])
      const required = router.currentRoute.value.meta.permission as string | undefined
      if (required && auth.me && !auth.has(required)) {
        void router.replace('/403')
      } else if (auth.me && [...auth.permissions].sort().join(',') !== before) {
        // 管理员改自己所在租户的角色时,自己也会被重载一次;权限没有实际变化就不打扰
        message.info('你的权限已更新')
      }
    })
  }

  const app = createApp(App)
  app.use(pinia)
  app.use(router)
  app.directive('permission', createPermissionDirective(auth))
  return { app, router, pinia }
}
