import { flushPromises } from '@vue/test-utils'
import { vi } from 'vitest'
import { createMemoryHistory } from 'vue-router'
import type { MeResp, NavMenu } from '@/api'
import { setupApp } from '@/app'

/** 后端返回错误的写法:`return fail(403, 2001, '没有权限执行该操作')`。 */
export class Failure {
  constructor(
    public status: number,
    public code: number,
    public message: string,
    public headers: Record<string, string> = {},
  ) {}
}

/** 成功响应但需要自定义响应头时使用:`return ok([], { 'X-Permission-Refreshed': 'true' })`。 */
export class Success {
  constructor(
    public data: unknown,
    public headers: Record<string, string> = {},
  ) {}
}

export const ok = (data: unknown, headers: Record<string, string> = {}) => new Success(data, headers)

export const fail = (status: number, code: number, message: string, headers: Record<string, string> = {}) =>
  new Failure(status, code, message, headers)

export interface RecordedCall {
  method: string
  path: string
  url: string
  body: unknown
}

type Handler = (call: RecordedCall) => unknown

/**
 * 假后端:替换全局 fetch。键是 "METHOD /path"(不含查询串),处理函数返回 data(自动包成 { code: 0, data })
 * 或 {@link Failure}。没有登记的请求直接让测试失败,避免漏掉意外的网络调用。
 */
export function fakeBackend(routes: Record<string, Handler>) {
  const calls: RecordedCall[] = []
  const impl = vi.fn((input: RequestInfo | URL, init?: RequestInit) => {
    const url = String(input)
    const method = (init?.method ?? 'GET').toUpperCase()
    const path = url.split('?')[0]!
    const call: RecordedCall = {
      method,
      path,
      url,
      body: typeof init?.body === 'string' && init.body ? JSON.parse(init.body) : undefined,
    }
    calls.push(call)
    const handler = routes[`${method} ${path}`]
    if (!handler) return Promise.reject(new Error(`测试里没有登记的请求: ${method} ${url}`))
    const result = handler(call)
    if (result instanceof Failure) {
      return Promise.resolve(
        new Response(JSON.stringify({ code: result.code, message: result.message }), {
          status: result.status,
          headers: { 'Content-Type': 'application/json', ...result.headers },
        }),
      )
    }
    const success = result instanceof Success ? result : new Success(result)
    return Promise.resolve(
      new Response(JSON.stringify({ code: 0, message: 'ok', data: success.data ?? null }), {
        status: 200,
        headers: { 'Content-Type': 'application/json', ...success.headers },
      }),
    )
  })
  vi.stubGlobal('fetch', impl)
  return {
    calls,
    called: (method: string, path: string) => calls.filter((c) => c.method === method && c.path === path),
  }
}

/** 种子菜单(与迁移脚本一致,路径为迁移 012 之后的形式):[id, parentId, 名称, 类型, 权限点, 路径, 组件]。 */
const SEED_MENUS: Array<[string, string, string, number, string | null, string, string | null]> = [
  ['1000', '0', '系统管理', 1, null, '/system', null],
  ['1001', '1000', '用户管理', 2, 'system:user:list', '/system/users', 'system/user/index'],
  ['1002', '1000', '角色管理', 2, 'system:role:list', '/system/roles', 'system/role/index'],
  ['1003', '1000', '部门管理', 2, 'system:dept:list', '/system/depts', 'system/dept/index'],
  ['1004', '1000', '字典管理', 2, 'system:dict:list', '/system/dicts', 'system/dict/index'],
  ['1005', '1000', '参数配置', 2, 'system:config:list', '/system/configs', 'system/config/index'],
  ['1006', '1000', '菜单管理', 2, 'system:menu:list', '/system/menus', 'system/menu/index'],
  ['1007', '1000', '租户管理', 2, 'system:tenant:list', '/system/tenants', 'system/tenant/index'],
  ['1008', '1000', '租户套餐', 2, 'system:tenant-package:list', '/system/tenant-packages', 'system/tenant-package/index'],
  ['1009', '1000', '安全体检', 2, 'system:security-check:view', '/system/security-check', 'system/security-check/index'],
  ['1010', '1000', '定时任务', 2, 'system:job:list', '/system/jobs', 'system/job/index'],
  ['2000', '0', '审计中心', 1, null, '/audit', null],
  ['2001', '2000', '操作日志', 2, 'audit:operate-log:list', '/audit/operate-logs', 'audit/operate-log/index'],
  ['2002', '2000', '登录日志', 2, 'audit:login-log:list', '/audit/login-logs', 'audit/login-log/index'],
]

/** 与服务端相同的裁剪规则:用户有权限的菜单,加上通向它们的目录。 */
export function navFor(permissions: string[]): NavMenu[] {
  const granted = new Set(permissions)
  const build = (parentId: string): NavMenu[] =>
    SEED_MENUS.filter((m) => m[1] === parentId)
      .map(([id, parent, name, type, permission, path, component]): NavMenu => ({
        id, parentId: parent, name, type, permission, path, component, icon: null, visible: true, keepAlive: true,
        children: build(id),
      }))
      .filter((node) => (node.type === 2 ? granted.has(node.permission!) : node.children.length > 0))
  return build('0')
}

export function me(permissions: string[], overrides: Partial<MeResp> = {}): MeResp {
  return {
    userId: '10',
    username: 'boss',
    nickname: '管理员',
    avatar: null,
    tenantId: '1',
    tenantCode: 'platform',
    tenantName: '平台',
    deptId: '100',
    mustChangePassword: false,
    permissions,
    menus: navFor(permissions),
    ...overrides,
  }
}

let host: HTMLElement | undefined

export function mountApp(startAt: string) {
  host = document.createElement('div')
  document.body.appendChild(host)
  const history = createMemoryHistory()
  history.replace(startAt)
  const result = setupApp(history)
  result.app.mount(host)
  return { ...result, host }
}

export function unmountApp() {
  host?.remove()
  host = undefined
  document.body.innerHTML = ''
  vi.unstubAllGlobals()
}

export async function settle(router: ReturnType<typeof setupApp>['router']) {
  await router.isReady()
  await flushPromises()
  // Ant Design Vue 的 Form 校验/提交内部有定时器,多等一拍让回调执行完
  await new Promise((resolve) => setTimeout(resolve, 30))
  await flushPromises()
}
