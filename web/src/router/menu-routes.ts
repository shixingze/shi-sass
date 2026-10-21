import type { NavMenu } from '@/api'
import type { Router } from 'vue-router'
import { resolveView } from './components'

/** 布局路由的名字:动态路由都挂在它下面,共用侧栏和顶栏。 */
export const LAYOUT_ROUTE = 'layout'

/** 应用自带页面的路径,菜单不能占用(后端创建菜单时同样拒绝)。 */
const RESERVED_PATHS = new Set(['/', '/login', '/change-password', '/dashboard', '/403'])
const PATH_PATTERN = /^\/[A-Za-z0-9/_-]*$/

/** 菜单能否成为一条路由:是菜单、路径合法、不占用自带页面、component 能在 views 下找到对应文件。侧栏用同一个判断,保证"点得到的一定打得开"。 */
export function isRoutableMenu(menu: NavMenu): menu is NavMenu & { path: string; component: string } {
  return (
    menu.type === 2 &&
    !!menu.path &&
    PATH_PATTERN.test(menu.path) &&
    !RESERVED_PATHS.has(menu.path) &&
    !!menu.component &&
    resolveView(menu.component) !== undefined
  )
}

function flatten(nodes: NavMenu[], out: NavMenu[] = []): NavMenu[] {
  for (const node of nodes) {
    out.push(node)
    flatten(node.children, out)
  }
  return out
}

interface State {
  names: string[]
  signature: string
}

const states = new WeakMap<Router, State>()

/**
 * 让路由表与导航树一致:先移除上次添加的,再按当前导航树添加。返回路由表是否发生了变化。
 * 路由守卫在每次导航前调用(登录、退出、权限被服务端重载之后,导航树都会变)。
 */
export function syncMenuRoutes(router: Router, menus: NavMenu[]): boolean {
  const seen = new Set<string>()
  const wanted = flatten(menus).filter(isRoutableMenu).filter((menu) => {
    if (seen.has(menu.path)) return false // 路径重复:后端不允许,这里兜底保留第一个
    seen.add(menu.path)
    return true
  })
  const signature = JSON.stringify(wanted.map((m) => [m.id, m.path, m.component, m.permission, m.name]))
  const state = states.get(router) ?? { names: [], signature: '[]' }
  if (signature === state.signature) {
    return false
  }

  state.names.forEach((name) => router.removeRoute(name))
  state.names = []
  for (const menu of wanted) {
    const name = `menu-${menu.id}`
    router.addRoute(LAYOUT_ROUTE, {
      name,
      path: menu.path,
      component: resolveView(menu.component)!,
      meta: { title: menu.name, permission: menu.permission ?? undefined, keepAlive: menu.keepAlive },
    })
    state.names.push(name)
  }
  state.signature = signature
  states.set(router, state)
  return true
}
