import AdminLayout from '@/layouts/AdminLayout.vue'
import { useAuthStore } from '@/stores/auth'
import ChangePasswordView from '@/views/ChangePasswordView.vue'
import DashboardView from '@/views/DashboardView.vue'
import ForbiddenView from '@/views/ForbiddenView.vue'
import LoginView from '@/views/LoginView.vue'
import NotFoundView from '@/views/NotFoundView.vue'
import { createRouter, createWebHistory, type RouterHistory } from 'vue-router'
import { LAYOUT_ROUTE, syncMenuRoutes } from './menu-routes'

/**
 * 路由。这里只有应用自带的页面(登录、改密、概览、403/404);业务页面的路径、标题、所需权限都来自服务端的菜单
 * (/auth/me 返回的导航树,见 menu-routes.ts),守卫在每次导航前把它们同步成路由。
 * meta.permission 声明访问所需权限点,缺少权限跳到 403;meta.public 的页面无需登录。
 * 新增业务页面:见 components.ts。
 */
export function createAppRouter(history: RouterHistory = createWebHistory()) {
  const router = createRouter({
    history,
    routes: [
      { path: '/login', component: LoginView, meta: { public: true, title: '登录' } },
      { path: '/change-password', component: ChangePasswordView, meta: { title: '修改密码' } },
      { path: '/403', component: ForbiddenView, meta: { title: '无权限' } },
      {
        path: '/',
        name: LAYOUT_ROUTE,
        component: AdminLayout,
        children: [
          { path: '', redirect: '/dashboard' },
          { path: 'dashboard', component: DashboardView, meta: { title: '概览' } },
        ],
      },
      { path: '/:pathMatch(.*)*', component: NotFoundView },
    ],
  })

  router.beforeEach(async (to) => {
    const auth = useAuthStore()
    if (!auth.loaded) {
      await auth.fetchMe()
    }
    // 路由表随登录用户的导航树变化(登录、退出、权限重载):变化之后目标地址可能刚刚才有对应的路由,重新匹配一次
    if (syncMenuRoutes(router, auth.me?.menus ?? [])) {
      return { path: to.path, query: to.query, hash: to.hash, replace: true }
    }
    if (to.meta.public) {
      return auth.me && to.path === '/login' ? '/' : true
    }
    if (!auth.me) {
      return { path: '/login', query: to.fullPath === '/' ? {} : { redirect: to.fullPath } }
    }
    if (auth.me.mustChangePassword && to.path !== '/change-password') {
      return '/change-password'
    }
    const required = to.meta.permission as string | undefined
    if (required && !auth.has(required)) {
      return '/403'
    }
    return true
  })

  return router
}
