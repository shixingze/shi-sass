import { ErrorCodes, type DeptResp, type MeResp, type NavMenu } from '@/api'
import { afterEach, describe, expect, it } from 'vitest'
import { loadIconLibrary } from '@/utils/icon-library'
import { fail, fakeBackend, me, mountApp, navFor, ok, settle, unmountApp } from './test-utils'

afterEach(unmountApp)

const dept: DeptResp = {
  id: '1850000000000000001', parentId: '0', name: '研发部', sort: 1, leaderId: null, status: 0, createdAt: '2026-10-18T00:00:00',
}

const node = (id: string, name: string, overrides: Partial<NavMenu> = {}): NavMenu => ({
  id, parentId: '0', name, type: 2, permission: 'system:dept:list', path: `/m/${id}`, component: 'system/dept/index',
  icon: null, visible: true, keepAlive: true, children: [], ...overrides,
})

const sideMenu = (host: HTMLElement) => host.querySelector('[data-testid="side-menu"]')?.textContent ?? ''

describe('menus come from the server', () => {
  it('renders directories as groups with their reachable menus, and nothing else', async () => {
    fakeBackend({ 'GET /api/v1/auth/me': () => me(['system:user:list', 'audit:login-log:list']) })
    const { router, host } = mountApp('/dashboard')
    await settle(router)

    const text = sideMenu(host)
    for (const label of ['概览', '系统管理', '用户管理', '审计中心', '登录日志']) expect(text).toContain(label)
    for (const label of ['角色管理', '操作日志', '租户管理']) expect(text).not.toContain(label)
  })

  it('takes path, title and component from the menu row instead of a built-in table', async () => {
    fakeBackend({
      'GET /api/v1/auth/me': () => me(['system:dept:list'], { menus: [node('9001', '组织架构', { path: '/hr/org' })] }),
      'GET /api/v1/system/depts': () => [dept],
    })
    const { router, host } = mountApp('/hr/org')
    await settle(router)

    expect(router.currentRoute.value.path).toBe('/hr/org')
    expect(host.textContent).toContain('研发部')
    expect(host.querySelector('.shi-header')?.textContent).toContain('组织架构')
    expect(sideMenu(host)).toContain('组织架构')
  })

  it('shows the menu hierarchy as a breadcrumb in the header', async () => {
    fakeBackend({ 'GET /api/v1/auth/me': () => me(['audit:login-log:list']) })
    const { router, host } = mountApp('/audit/login-logs')
    await settle(router)

    const crumbs = [...host.querySelectorAll<HTMLElement>('[data-testid="breadcrumb"] .ant-breadcrumb-link')].map((el) =>
      el.textContent?.trim(),
    )
    // 概览 → 目录 → 当前页;目录本身没有路径,只有首页那一项是链接
    expect(crumbs).toEqual(['概览', '审计中心', '登录日志'])
    expect(host.querySelector('[data-testid="breadcrumb"] a')?.textContent?.trim()).toBe('概览')
  })

  it('shows a single crumb on the dashboard', async () => {
    fakeBackend({ 'GET /api/v1/auth/me': () => me([]) })
    const { router, host } = mountApp('/dashboard')
    await settle(router)

    const crumbs = [...host.querySelectorAll<HTMLElement>('[data-testid="breadcrumb"] .ant-breadcrumb-link')].map((el) =>
      el.textContent?.trim(),
    )
    expect(crumbs).toEqual(['概览'])
    expect(host.querySelector('[data-testid="breadcrumb"] a')).toBeNull()
  })

  it('renders the icon bound on the menu row in the sidebar', async () => {
    // 图标库在浏览器里是异步 chunk,这里先预热,避免断言卡在 import 时序上
    await loadIconLibrary()
    fakeBackend({
      'GET /api/v1/auth/me': () =>
        me(['system:dept:list'], { menus: [node('9004', '组织架构', { path: '/hr/org', icon: 'SettingOutlined' })] }),
      'GET /api/v1/system/depts': () => [dept],
    })
    const { router, host } = mountApp('/hr/org')
    await settle(router)
    await settle(router)

    const sidebar = host.querySelector<HTMLElement>('[data-testid="side-menu"]')!
    // 概览写死用 Dashboard 图标,菜单行用自己绑定的图标(SVG 的 class 是 anticon-<name>)
    expect(sidebar.querySelector('.anticon-dashboard')).not.toBeNull()
    expect(sidebar.querySelector('.anticon-setting')).not.toBeNull()
  })

  it('drops an unknown icon name instead of breaking the sidebar', async () => {
    fakeBackend({
      'GET /api/v1/auth/me': () =>
        me(['system:dept:list'], { menus: [node('9005', '组织架构', { path: '/hr/org', icon: 'NotAnIcon' })] }),
      'GET /api/v1/system/depts': () => [dept],
    })
    const { router, host } = mountApp('/hr/org')
    await settle(router)
    await settle(router)

    expect(sideMenu(host)).toContain('组织架构')
    expect(host.querySelector('.anticon-notanicon')).toBeNull()
  })

  it('keeps a hidden menu routable but out of the sidebar', async () => {
    fakeBackend({
      'GET /api/v1/auth/me': () => me(['system:dept:list'], { menus: [node('9002', '隐藏页', { path: '/hr/hidden', visible: false })] }),
      'GET /api/v1/system/depts': () => [dept],
    })
    const { router, host } = mountApp('/hr/hidden')
    await settle(router)

    expect(host.textContent).toContain('研发部')
    expect(sideMenu(host)).not.toContain('隐藏页')
  })

  it('ignores menus this build has no page for, and menus that try to take over a built-in page', async () => {
    fakeBackend({
      'GET /api/v1/auth/me': () =>
        me(['system:dept:list'], {
          menus: [
            node('9003', '未上线页面', { path: '/hr/future', component: 'hr/future/index' }),
            node('9004', '劫持登录', { path: '/login' }),
            node('9005', '路径非法', { path: '/a b' }),
          ],
        }),
    })
    const { router, host } = mountApp('/hr/future')
    await settle(router)

    expect(host.textContent).toContain('页面不存在')
    expect(router.currentRoute.value.path).toBe('/hr/future')
    for (const label of ['未上线页面', '劫持登录', '路径非法']) expect(sideMenu(host)).not.toContain(label)
    expect(router.resolve('/login').matched.at(-1)?.meta.public).toBe(true)
  })

  it('does not show a directory whose entries are all unavailable', async () => {
    const directory: NavMenu = node('9006', '空目录', {
      type: 1, permission: null, path: '/hr', component: null,
      children: [node('9007', '待上线', { parentId: '9006', component: 'hr/none/index' })],
    })
    fakeBackend({ 'GET /api/v1/auth/me': () => me([], { menus: [directory] }) })
    const { router, host } = mountApp('/dashboard')
    await settle(router)

    expect(sideMenu(host)).not.toContain('空目录')
  })
})

describe('menus follow the session', () => {
  it('picks up a newly granted menu as soon as the server reloads permissions, without a new login', async () => {
    const state: { me: MeResp } = { me: me([]) }
    fakeBackend({
      'GET /api/v1/auth/me': () => state.me,
      'GET /api/v1/system/depts': () => {
        // 管理员此时给当前用户授了部门管理:服务端在响应上标记"权限已重载"
        state.me = me(['system:dept:list'])
        return ok([dept], { 'X-Permission-Refreshed': 'true' })
      },
      'GET /api/v1/system/users': () => ({ records: [], total: 0, page: 1, size: 10 }),
    })
    const { router, host } = mountApp('/dashboard')
    await settle(router)
    expect(sideMenu(host)).not.toContain('部门管理')
    expect(router.hasRoute('menu-1003')).toBe(false)

    // 任意一次接口调用都会带回"权限已重载"的提示
    const { api } = await import('@/api')
    await api.depts.list()
    await settle(router)

    expect(sideMenu(host)).toContain('部门管理')
    expect(router.hasRoute('menu-1003')).toBe(true)
    await router.push('/system/depts')
    await settle(router)
    expect(router.currentRoute.value.path).toBe('/system/depts')
  })

  it('removes the routes of the previous user when the session ends', async () => {
    const state: { me: MeResp | null } = { me: me(['system:dept:list']) }
    fakeBackend({
      'GET /api/v1/auth/csrf': () => null,
      'GET /api/v1/auth/me': () => state.me ?? fail(401, ErrorCodes.UNAUTHORIZED, '未登录'),
      'POST /api/v1/auth/logout': () => {
        state.me = null
        return null
      },
      'GET /api/v1/system/depts': () => [dept],
    })
    const { router, host } = mountApp('/system/depts')
    await settle(router)
    expect(router.hasRoute('menu-1003')).toBe(true)

    host.querySelector<HTMLButtonElement>('[data-testid="user-area"]')!.click()
    await settle(router)
    host.querySelector<HTMLButtonElement>('[data-testid="logout"]')!.click()
    await settle(router)

    expect(router.currentRoute.value.path).toBe('/login')
    expect(router.hasRoute('menu-1003')).toBe(false)
    await router.push('/system/depts')
    await settle(router)
    expect(router.currentRoute.value.path).toBe('/login')
  })
})

describe('the test fixture mirrors the server rules', () => {
  it('navFor keeps only reachable menus and the directories leading to them', () => {
    const tree = navFor(['system:dept:list'])
    expect(tree.map((n) => n.name)).toEqual(['系统管理'])
    expect(tree[0]!.children.map((n) => n.name)).toEqual(['部门管理'])
  })
})
