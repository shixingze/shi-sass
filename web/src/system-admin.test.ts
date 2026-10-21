import { ErrorCodes, type RoleResp, type UserResp } from '@/api'
import { afterEach, describe, expect, it } from 'vitest'
import { fail, fakeBackend, me, mountApp, ok, settle, unmountApp } from './test-utils'

afterEach(unmountApp)

describe('permission refresh after the server reloads this session', () => {
  /** 假后端:me 返回 state.perms;部门接口在 state.reloaded 时带上 X-Permission-Refreshed。 */
  function backend(state: { perms: string[]; deptStatus: number; reloaded: boolean }) {
    return fakeBackend({
      'GET /api/v1/auth/me': () => me(state.perms),
      'GET /api/v1/system/depts': () => {
        const headers: Record<string, string> = state.reloaded ? { 'X-Permission-Refreshed': 'true' } : {}
        return state.deptStatus === 200 ? ok([], headers) : fail(state.deptStatus, ErrorCodes.FORBIDDEN, '没有权限执行该操作', headers)
      },
    })
  }

  it('moves the user to the 403 page when the current page is no longer permitted', async () => {
    const state = { perms: ['system:dept:list'], deptStatus: 200, reloaded: false }
    backend(state)
    const { router, host } = mountApp('/system/depts')
    await settle(router)
    expect(router.currentRoute.value.path).toBe('/system/depts')
    expect(host.querySelector('[data-testid="side-menu"]')?.textContent).toContain('部门管理')

    // 管理员在别处收回了权限:下一次请求被拒绝,且响应头告知权限已重载
    Object.assign(state, { perms: [], deptStatus: 403, reloaded: true })
    await router.push('/dashboard')
    await settle(router)
    await router.push('/system/depts')
    await settle(router)

    expect(router.currentRoute.value.path).toBe('/403')
    expect(host.querySelector('[data-testid="forbidden"]')).not.toBeNull()
  })

  it('refreshes the menu in place when permissions are granted', async () => {
    const state = { perms: ['system:dept:list'], deptStatus: 200, reloaded: false }
    backend(state)
    const { router, host } = mountApp('/system/depts')
    await settle(router)
    expect(host.querySelector('[data-testid="side-menu"]')?.textContent).not.toContain('角色管理')

    Object.assign(state, { perms: ['system:dept:list', 'system:role:list'], reloaded: true })
    await router.push('/dashboard')
    await settle(router)
    await router.push('/system/depts')
    await settle(router)

    expect(router.currentRoute.value.path).toBe('/system/depts')
    expect(host.querySelector('[data-testid="side-menu"]')?.textContent).toContain('角色管理')
  })
})

describe('user management page', () => {
  const user = (id: string, username: string, overrides: Partial<UserResp> = {}): UserResp => ({
    id, deptId: '100', username, nickname: `${username}-姓名`, email: null, mobile: null, avatar: null, status: 0,
    mustChangePassword: false, lockedUntil: null, lastLoginAt: null, lastLoginIp: null, remark: null,
    createdAt: '2026-10-18T00:00:00', roles: [{ id: '1', code: 'tenant_admin', name: '租户管理员', status: 0 }], ...overrides,
  })

  function backend(users: UserResp[]) {
    return fakeBackend({
      'GET /api/v1/auth/me': () => me(['system:user:list', 'system:user:update', 'system:user:delete']),
      'GET /api/v1/system/users': () => ({ records: users, total: users.length, page: 1, size: 10 }),
      'GET /api/v1/system/depts': () => [{ id: '100', parentId: '0', name: '总部', sort: 0, leaderId: null, status: 0, createdAt: '' }],
      'GET /api/v1/system/roles/options': () => [],
    })
  }

  const visibleLinks = (host: HTMLElement, label: string) =>
    [...host.querySelectorAll<HTMLElement>('a')].filter((a) => a.textContent === label && a.style.display !== 'none')

  it('lists users with their roles and resolves department names', async () => {
    const api = backend([user('10', 'boss'), user('11', 'alice')])
    const { router, host } = mountApp('/system/users')
    await settle(router)

    expect(api.called('GET', '/api/v1/system/users')[0]?.url).toContain('page=1&size=10')
    const text = host.textContent ?? ''
    expect(text).toContain('alice-姓名')
    expect(text).toContain('租户管理员')
    expect(text).toContain('总部')
  })

  it('only offers the actions the user is permitted to, and never on their own row', async () => {
    backend([user('10', 'boss'), user('11', 'alice')])
    const { router, host } = mountApp('/system/users')
    await settle(router)

    expect(visibleLinks(host, '编辑')).toHaveLength(2) // 有 update:自己的行也可编辑资料
    expect(visibleLinks(host, '删除')).toHaveLength(1) // 有 delete,但不能删除自己
    expect(visibleLinks(host, '重置密码')).toHaveLength(0) // 没有 reset-password
    expect(visibleLinks(host, '强制下线')).toHaveLength(0)
    expect(host.querySelector<HTMLElement>('[data-testid="user-create"]')!.parentElement!.style.display).toBe('')
  })

  it('sends the typed filters when searching', async () => {
    const api = backend([user('11', 'alice')])
    const { router, host } = mountApp('/system/users')
    await settle(router)

    const input = host.querySelector<HTMLInputElement>('input[placeholder="登录名 / 姓名 / 手机号"]')!
    input.value = ' ali '
    input.dispatchEvent(new Event('input', { bubbles: true }))
    host.querySelector('form')!.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }))
    await settle(router)

    const last = api.called('GET', '/api/v1/system/users').at(-1)!
    expect(last.url).toContain('keyword=ali')
    expect(last.url).toContain('page=1')
  })
})

describe('department tree page', () => {
  const dept = (id: string, parentId: string, name: string, sort = 0) => ({
    id, parentId, name, sort, leaderId: null, status: 0, createdAt: '2026-10-18T00:00:00',
  })
  const depts = [dept('100', '0', '平台总部'), dept('101', '100', '研发部'), dept('102', '101', '前端组')]

  function backend(rows = depts) {
    return fakeBackend({
      'GET /api/v1/auth/me': () => me(['system:dept:list', 'system:dept:create', 'system:dept:delete']),
      'GET /api/v1/system/depts': () => rows,
      'POST /api/v1/system/depts': (call) => ({ ...dept('200', '100', '新部门'), ...(call.body as object) }),
    })
  }

  it('renders the flat list as an expandable tree instead of a plain table', async () => {
    backend()
    const { router, host } = mountApp('/system/depts')
    await settle(router)

    // 三层结构:根节点的行有展开图标,子节点缩进渲染在同一张表里
    expect(host.querySelectorAll('.ant-table-row-expand-icon').length).toBeGreaterThan(0)
    const text = host.textContent ?? ''
    expect(text).toContain('平台总部')
    expect(text).toContain('研发部')
    expect(text).toContain('前端组')
  })

  it('keeps the search bar as filters and puts creating into a modal', async () => {
    backend([...depts, dept('103', '100', '财务部')])
    const { router, host } = mountApp('/system/depts')
    await settle(router)

    // 顶部是查询表单,不再是一个新增表单
    expect(host.querySelector('[data-testid="dept-search"]')).not.toBeNull()
    expect(host.querySelector('[data-testid="dept-create"]')).not.toBeNull()
    expect(host.textContent).toContain('财务部')

    const input = host.querySelector<HTMLInputElement>('input[placeholder="部门名称"]')!
    input.value = '前端'
    input.dispatchEvent(new Event('input', { bubbles: true }))
    host.querySelector('form')!.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }))
    await settle(router)

    const text = host.textContent ?? ''
    expect(text).toContain('前端组')
    expect(text).toContain('研发部') // 祖先保留,树结构不断
    expect(text).not.toContain('财务部') // 不命中的节点被过滤掉
  })

  it('filters by 上级部门 and keeps the whole subtree', async () => {
    backend([...depts, dept('103', '0', '财务部')])
    const { router, host } = mountApp('/system/depts')
    await settle(router)

    const select = host.querySelector<HTMLElement>('.ant-select-selector')!
    select.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
    await settle(router)
    const option = [...document.body.querySelectorAll<HTMLElement>('.ant-select-item-option')].find((o) =>
      o.textContent?.includes('研发部'),
    )
    option!.click()
    await settle(router)
    host.querySelector('form')!.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }))
    await settle(router)

    const text = host.textContent ?? ''
    expect(text).toContain('前端组') // 子树的子孙仍然可见
    expect(text).not.toContain('财务部')
  })

  it('adds a child under a row from the list', async () => {
    const api = backend()
    const { router, host } = mountApp('/system/depts')
    await settle(router)

    host.querySelectorAll<HTMLElement>('[data-testid="dept-add-child"]')[0]!.click()
    await settle(router)

    const modalTitle = document.body.querySelector('.ant-modal-title')?.textContent ?? ''
    expect(modalTitle).toContain('平台总部')

    const input = document.body.querySelector<HTMLInputElement>('input[placeholder="例如:研发部"]')!
    input.value = '运营部'
    input.dispatchEvent(new Event('input', { bubbles: true }))
    document.body.querySelector<HTMLElement>('.ant-modal-footer .ant-btn-primary')!.click()
    await settle(router)

    expect(api.called('POST', '/api/v1/system/depts')[0]?.body).toMatchObject({ parentId: '100', name: '运营部' })
  })
})

describe('role authorization tree', () => {
  const role: RoleResp = {
    id: '9', code: 'ops', name: '运维', type: 2, dataScope: 4, sort: 0, status: 0, remark: null, createdAt: '2026-10-18T00:00:00',
  }
  const builtin: RoleResp = { ...role, id: '1', code: 'tenant_admin', name: '租户管理员', type: 1, dataScope: 1 }

  function backend(r: RoleResp) {
    return fakeBackend({
      'GET /api/v1/auth/me': () => me(['system:role:list', 'system:role:assign-menu']),
      'GET /api/v1/system/roles': () => ({ records: [r], total: 1, page: 1, size: 10 }),
      [`GET /api/v1/system/roles/${r.id}`]: () => ({ role: r, menuIds: [], deptIds: [] }),
      'GET /api/v1/system/roles/assignable-menus': () => [
        { id: '1000', parentId: '0', name: '系统管理', type: 1, permission: null, sort: 1 },
        { id: '1001', parentId: '1000', name: '用户管理', type: 2, permission: 'system:user:list', sort: 1 },
        { id: '1101', parentId: '1001', name: '用户新增', type: 3, permission: 'system:user:create', sort: 1 },
        { id: '1102', parentId: '1001', name: '用户修改', type: 3, permission: 'system:user:update', sort: 2 },
      ],
      [`PUT /api/v1/system/roles/${r.id}/menus`]: () => ({ role: r, menuIds: [], deptIds: [] }),
      [`PUT /api/v1/system/roles/${r.id}/data-scope`]: () => ({ role: r, menuIds: [], deptIds: [] }),
      'GET /api/v1/system/depts': () => [],
    })
  }

  const checkboxOf = (title: string) => {
    const node = [...document.body.querySelectorAll<HTMLElement>('.ant-tree-treenode')].find((n) => n.textContent?.includes(title))
    expect(node, `树里找不到 ${title}`).toBeDefined()
    return node!.querySelector<HTMLElement>('.ant-tree-checkbox')!
  }
  const isChecked = (title: string) => checkboxOf(title).classList.contains('ant-tree-checkbox-checked')

  async function openGrant(r: RoleResp) {
    const api = backend(r)
    const { router, host } = mountApp('/system/roles')
    await settle(router)
    host.querySelector<HTMLElement>('[data-testid="role-grant"]')!.click()
    await settle(router)
    return { router, api }
  }

  it('ticking a button also ticks the menu it lives under, and unticking the menu clears its buttons', async () => {
    const { router } = await openGrant(role)

    checkboxOf('用户新增').click()
    await settle(router)
    expect(isChecked('用户新增')).toBe(true)
    expect(isChecked('用户管理')).toBe(true) // 自动勾选所在菜单
    expect(isChecked('系统管理')).toBe(true)
    expect(isChecked('用户修改')).toBe(false) // 同级不受影响

    checkboxOf('用户管理').click()
    await settle(router)
    expect(isChecked('用户管理')).toBe(false)
    expect(isChecked('用户新增')).toBe(false) // 取消菜单时一并取消其下按钮
  })

  it('saves exactly the ticked menus and the data scope', async () => {
    const { router, api } = await openGrant(role)

    checkboxOf('用户修改').click()
    await settle(router)
    document.body.querySelector<HTMLElement>('[data-testid="grant-save"]')!.click()
    await settle(router)

    const menus = api.called('PUT', '/api/v1/system/roles/9/menus')[0]?.body as { menuIds: string[] }
    expect([...menus.menuIds].sort()).toEqual(['1000', '1001', '1102'])
    expect(api.called('PUT', '/api/v1/system/roles/9/data-scope')[0]?.body).toEqual({ dataScope: 4, deptIds: [] })
  })

  it('shows built-in roles read-only without a save button', async () => {
    await openGrant(builtin)
    expect(document.body.textContent).toContain('内置角色的授权由平台维护')
    expect(document.body.querySelector('[data-testid="grant-save"]')).toBeNull()
  })
})
