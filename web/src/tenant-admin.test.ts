import type { MenuResp, PackageResp, TenantResp } from '@/api'
import { afterEach, describe, expect, it } from 'vitest'
import { fakeBackend, me, mountApp, settle, unmountApp } from './test-utils'

afterEach(unmountApp)

const visibleLinks = (root: ParentNode, label: string) =>
  [...root.querySelectorAll<HTMLElement>('a')].filter((a) => a.textContent === label && a.style.display !== 'none')

const typeInto = (input: HTMLInputElement, value: string) => {
  input.value = value
  input.dispatchEvent(new Event('input', { bubbles: true }))
}

describe('tenant package editor', () => {
  const pkg = (overrides: Partial<PackageResp> = {}): PackageResp => ({
    id: '5', name: '基础版', status: 0, remark: null, builtin: false, tenantCount: 2, createdAt: '2026-10-19T00:00:00', ...overrides,
  })
  const MENU_OPTIONS = [
    { id: '1000', parentId: '0', name: '系统管理', type: 1, permission: null, sort: 1 },
    { id: '1001', parentId: '1000', name: '用户管理', type: 2, permission: 'system:user:list', sort: 1 },
    { id: '1101', parentId: '1001', name: '用户新增', type: 3, permission: 'system:user:create', sort: 1 },
    { id: '1102', parentId: '1001', name: '用户修改', type: 3, permission: 'system:user:update', sort: 2 },
  ]

  function backend(records: PackageResp[]) {
    return fakeBackend({
      'GET /api/v1/auth/me': () => me(['system:tenant-package:list', 'system:tenant-package:update']),
      'GET /api/v1/system/tenant-packages': () => ({ records, total: records.length, page: 1, size: 10 }),
      'GET /api/v1/system/tenant-packages/menu-options': () => MENU_OPTIONS,
      'GET /api/v1/system/tenant-packages/5': () => ({ pkg: pkg(), menuIds: ['1000', '1001', '1101'] }),
      'PUT /api/v1/system/tenant-packages/5': () => ({ pkg: pkg(), menuIds: [] }),
      'PUT /api/v1/system/tenant-packages/1': () => ({ pkg: pkg({ id: '1', builtin: true }), menuIds: [] }),
    })
  }

  const checkboxOf = (title: string) => {
    const node = [...document.body.querySelectorAll<HTMLElement>('.ant-tree-treenode')].find((n) => n.textContent?.includes(title))
    expect(node, `树里找不到 ${title}`).toBeDefined()
    return node!.querySelector<HTMLElement>('.ant-tree-checkbox')!
  }
  const isChecked = (title: string) => checkboxOf(title).classList.contains('ant-tree-checkbox-checked')

  it('loads the current menus, warns about tenants in use, and saves exactly the ticked menus', async () => {
    const api = backend([pkg()])
    const { router, host } = mountApp('/system/tenant-packages')
    await settle(router)

    host.querySelector<HTMLElement>('[data-testid="package-edit"]')!.click()
    await settle(router)

    expect(document.body.textContent).toContain('有 2 个租户正在使用该套餐')
    expect(isChecked('用户管理')).toBe(true)
    expect(isChecked('用户新增')).toBe(true)
    expect(isChecked('用户修改')).toBe(false)

    checkboxOf('用户修改').click()
    await settle(router)
    document.body.querySelector<HTMLElement>('[data-testid="package-save"]')!.click()
    await settle(router)

    const body = api.called('PUT', '/api/v1/system/tenant-packages/5')[0]?.body as { menuIds: string[]; name: string; status: number }
    expect([...body.menuIds].sort()).toEqual(['1000', '1001', '1101', '1102'])
    expect(body.name).toBe('基础版')
    expect(body.status).toBe(0)
  })

  it('shows the built-in package without a menu tree and never submits menus or status for it', async () => {
    const api = backend([pkg({ id: '1', name: '平台内置套餐', builtin: true, tenantCount: 1 })])
    const { router, host } = mountApp('/system/tenant-packages')
    await settle(router)

    expect(visibleLinks(host, '删除')).toHaveLength(0)
    host.querySelector<HTMLElement>('[data-testid="package-edit"]')!.click()
    await settle(router)

    expect(document.body.textContent).toContain('随菜单增删自动维护')
    expect(document.body.querySelector('[data-testid="menu-tree"]')).toBeNull()
    document.body.querySelector<HTMLElement>('[data-testid="package-save"]')!.click()
    await settle(router)

    const body = api.called('PUT', '/api/v1/system/tenant-packages/1')[0]?.body as Record<string, unknown>
    expect(body).not.toHaveProperty('menuIds')
    expect(body).not.toHaveProperty('status')
    expect(api.called('GET', '/api/v1/system/tenant-packages/menu-options')).toHaveLength(0)
  })
})

describe('tenant list', () => {
  const tenant = (overrides: Partial<TenantResp> = {}): TenantResp => ({
    id: '20', code: 'acme', name: 'Acme', packageId: '5', packageName: '基础版', contactName: '张***', contactPhone: '138****1234',
    domain: null, maxUsers: -1, expireAt: null, status: 0, remark: null, platform: false, createdAt: '2026-10-19T00:00:00', ...overrides,
  })
  const platform = tenant({ id: '1', code: 'platform', name: '平台', packageId: '1', packageName: '平台内置套餐', platform: true })

  function backend(records: TenantResp[]) {
    return fakeBackend({
      'GET /api/v1/auth/me': () => me(['system:tenant:list', 'system:tenant:update', 'system:tenant:delete']),
      'GET /api/v1/system/tenants': () => ({ records, total: records.length, page: 1, size: 10 }),
      'GET /api/v1/system/tenant-packages/options': () => [{ id: '5', name: '基础版' }],
      'PUT /api/v1/system/tenants/20': () => tenant(),
      'PUT /api/v1/system/tenants/1': () => platform,
    })
  }

  it('never offers delete or a status switch for the platform tenant', async () => {
    backend([platform, tenant()])
    const { router, host } = mountApp('/system/tenants')
    await settle(router)

    expect(visibleLinks(host, '编辑')).toHaveLength(2)
    expect(visibleLinks(host, '删除')).toHaveLength(1)
    expect(host.querySelectorAll('[data-testid="tenant-status"]')).toHaveLength(1)
    expect(host.textContent).toContain('永久')
    expect(host.textContent).toContain('不限')
  })

  it('resubmits the masked contact details unchanged so the server keeps the real values', async () => {
    const api = backend([platform, tenant()])
    const { router, host } = mountApp('/system/tenants')
    await settle(router)

    host.querySelectorAll<HTMLElement>('[data-testid="tenant-edit"]')[1]!.click()
    await settle(router)
    const modal = document.body.querySelector('.ant-modal')!
    const name = [...modal.querySelectorAll<HTMLInputElement>('input.ant-input')].find((i) => i.value === 'Acme')!
    typeInto(name, 'Acme 科技')
    modal.querySelector<HTMLElement>('.ant-btn-primary')!.click()
    await settle(router)

    const body = api.called('PUT', '/api/v1/system/tenants/20')[0]?.body as Record<string, unknown>
    expect(body).toMatchObject({
      name: 'Acme 科技', packageId: '5', contactName: '张***', contactPhone: '138****1234', maxUsers: -1, status: 0, expireAt: null,
    })
  })
})

describe('menu management', () => {
  const menu = (id: string, parentId: string, name: string, type: number, overrides: Partial<MenuResp> = {}): MenuResp => ({
    id, parentId, name, type, permission: type === 1 ? null : `perm:${id}`, path: type === 3 ? null : `/p${id}`, component: null, icon: null,
    sort: 1, visible: 1, keepAlive: 1, status: 0, seed: true, createdAt: '2026-10-19T00:00:00', ...overrides,
  })
  const MENUS = [
    menu('1000', '0', '系统管理', 1),
    menu('1001', '1000', '用户管理', 2),
    menu('1101', '1001', '用户新增', 3),
    menu('90001', '1001', '自定义按钮', 3, { seed: false }),
  ]

  function backend() {
    return fakeBackend({
      'GET /api/v1/auth/me': () => me(['system:menu:list', 'system:menu:create', 'system:menu:update', 'system:menu:delete']),
      'GET /api/v1/system/menus': () => MENUS,
      'POST /api/v1/system/menus': () => MENUS[3],
    })
  }

  it('offers delete only for non-seed menus and child creation only under directories and menus', async () => {
    backend()
    const { router, host } = mountApp('/system/menus')
    await settle(router)

    expect(host.textContent).toContain('自定义按钮')
    expect(visibleLinks(host, '删除')).toHaveLength(1)
    expect(visibleLinks(host, '新增子级')).toHaveLength(2) // 目录和菜单;按钮下不能再有子级
  })

  it('creates a button under a menu with the parent id and a trimmed permission', async () => {
    const api = backend()
    const { router, host } = mountApp('/system/menus')
    await settle(router)

    const addChild = host.querySelectorAll<HTMLElement>('[data-testid="menu-add-child"]')[1]! // 用户管理(菜单)
    addChild.click()
    await settle(router)
    const modal = document.body.querySelector('.ant-modal')!
    expect(modal.textContent).toContain('在「用户管理」下新增')
    const inputs = [...modal.querySelectorAll<HTMLInputElement>('input.ant-input')]
    typeInto(inputs[0]!, '导出')
    typeInto(inputs[1]!, ' system:user:export ')
    modal.querySelector<HTMLElement>('.ant-btn-primary')!.click()
    await settle(router)

    const body = api.called('POST', '/api/v1/system/menus')[0]?.body as Record<string, unknown>
    expect(body).toMatchObject({ parentId: '1001', name: '导出', type: 3, permission: 'system:user:export' })
    expect(body).not.toHaveProperty('path')
  })
})

describe('reset tenant admin password', () => {
  const tenant = (overrides: Partial<TenantResp> = {}): TenantResp => ({
    id: '20', code: 'acme', name: 'Acme', packageId: '5', packageName: '基础版', contactName: null, contactPhone: null,
    domain: null, maxUsers: -1, expireAt: null, status: 0, remark: null, platform: false, createdAt: '2026-10-19T00:00:00', ...overrides,
  })
  const platform = tenant({ id: '1', code: 'platform', name: '平台', packageId: '1', platform: true })
  const ADMIN = { userId: '31', username: 'acme_admin', nickname: '租户管理员', status: 0 }

  function backend(permissions: string[], admins = [ADMIN]) {
    return fakeBackend({
      'GET /api/v1/auth/me': () => me(permissions),
      'GET /api/v1/system/tenants': () => ({ records: [platform, tenant()], total: 2, page: 1, size: 10 }),
      'GET /api/v1/system/tenant-packages/options': () => [{ id: '5', name: '基础版' }],
      'GET /api/v1/system/tenants/20/admins': () => admins,
      'POST /api/v1/system/tenants/20/reset-admin-password': () => ({ generatedPassword: 'Gen-Passw0rd-xyz' }),
    })
  }

  const submit = () => document.body.querySelector<HTMLElement>('.ant-modal .ant-btn-primary')!
  const reasonBox = () => document.body.querySelector<HTMLTextAreaElement>('.ant-modal textarea')!

  it('is offered only to holders of its own permission, and never for the platform tenant', async () => {
    backend(['system:tenant:list', 'system:tenant:update'])
    const first = mountApp('/system/tenants')
    await settle(first.router)
    expect(visibleLinks(first.host, '重置管理员密码')).toHaveLength(0)
    unmountApp()

    backend(['system:tenant:list', 'system:tenant:reset-admin-password'])
    const second = mountApp('/system/tenants')
    await settle(second.router)
    expect(visibleLinks(second.host, '重置管理员密码')).toHaveLength(1) // 平台租户那一行没有
  })

  it('requires a reason, sends the chosen admin, and shows the generated password once', async () => {
    const api = backend(['system:tenant:list', 'system:tenant:reset-admin-password'])
    const { router, host } = mountApp('/system/tenants')
    await settle(router)

    host.querySelector<HTMLElement>('[data-testid="tenant-reset-admin"]')!.click()
    await settle(router)
    expect(api.called('GET', '/api/v1/system/tenants/20/admins')).toHaveLength(1)
    expect(document.body.textContent).toContain('acme_admin')

    submit().click()
    await settle(router)
    expect(api.called('POST', '/api/v1/system/tenants/20/reset-admin-password')).toHaveLength(0) // 没有原因,不发请求

    typeInto(reasonBox() as unknown as HTMLInputElement, '管理员离职,密码遗失(工单 RC-1)')
    submit().click()
    await settle(router)

    const body = api.called('POST', '/api/v1/system/tenants/20/reset-admin-password')[0]?.body as Record<string, unknown>
    expect(body).toEqual({ userId: '31', reason: '管理员离职,密码遗失(工单 RC-1)' })
    expect(document.body.querySelector('[data-testid="reset-admin-password"]')?.textContent).toContain('Gen-Passw0rd-xyz')

    document.body.querySelector<HTMLElement>('[data-testid="reset-admin-close"]')!.click()
    await settle(router)
    expect(document.body.querySelector('[data-testid="reset-admin-password"]')).toBeNull()
  })

  it('does not let the platform reset a tenant that has no usable admin', async () => {
    const api = backend(['system:tenant:list', 'system:tenant:reset-admin-password'], [{ ...ADMIN, status: 1 }])
    const { router, host } = mountApp('/system/tenants')
    await settle(router)

    host.querySelector<HTMLElement>('[data-testid="tenant-reset-admin"]')!.click()
    await settle(router)
    typeInto(reasonBox() as unknown as HTMLInputElement, '管理员账号已停用的情况')
    submit().click()
    await settle(router)

    expect(api.called('POST', '/api/v1/system/tenants/20/reset-admin-password')).toHaveLength(0)
  })
})
