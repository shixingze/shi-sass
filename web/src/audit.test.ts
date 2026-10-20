import type { AuditLogResp, LoginLogResp, UserResp } from '@/api'
import ChangesTable from '@/components/ChangesTable.vue'
import { mount } from '@vue/test-utils'
import { afterEach, describe, expect, it } from 'vitest'
import { fakeBackend, me, mountApp, settle, unmountApp } from './test-utils'
import { toInstant } from './utils/format'

afterEach(unmountApp)

const log = (id: string, overrides: Partial<AuditLogResp> = {}): AuditLogResp => ({
  id, actorType: 1, userId: '10', username: 'boss', onBehalfOf: null, module: '用户管理', action: '修改用户', opType: 2,
  bizType: 'user', bizId: '11', httpMethod: 'PUT', requestUri: '/api/v1/system/users/11', requestParams: null,
  changes: [], clientIp: '127.0.0.1', userAgent: 'test', traceId: 'trace-1', resultCode: 0, errorMessage: null,
  durationMs: 12, createdAt: '2026-10-19T01:02:03', ...overrides,
})

const page = <T,>(records: T[]) => ({ records, total: records.length, page: 1, size: 20 })

describe('operate log page', () => {
  const changes: AuditLogResp['changes'] = [
    { field: 'nickname', label: '昵称', old: '旧昵称', new: '新昵称', level: 'INTERNAL' },
    { field: 'email', label: '邮箱', old: 'al***om', new: 'bo***om', level: 'CONFIDENTIAL' },
    { field: 'mobile', label: '手机号', level: 'RESTRICTED' },
    { field: 'remark', label: '备注', old: null, new: 'x', level: 'INTERNAL' },
  ]

  function backend() {
    return fakeBackend({
      'GET /api/v1/auth/me': () => me(['audit:operate-log:list']),
      'GET /api/v1/audit/operate-logs': () =>
        page([log('1', { changes }), log('2', { action: '删除用户', opType: 3, resultCode: 2001, errorMessage: '没有权限执行该操作', username: 'a1' })]),
    })
  }

  it('lists operations with their outcome and offers no write actions', async () => {
    const api = backend()
    const { router, host } = mountApp('/audit/operate-logs')
    await settle(router)

    const text = host.textContent ?? ''
    expect(text).toContain('修改用户')
    expect(text).toContain('删除用户')
    expect(text).toContain('成功')
    expect(text).toContain('失败 2001')
    expect(text).toContain('user:11')
    // 时间按 UTC 解析再用本地时区显示:不应原样输出 ISO 串
    expect(text).not.toContain('2026-10-19T01:02:03')
    expect(api.called('GET', '/api/v1/audit/operate-logs')[0]?.url).toContain('page=1&size=20')
    expect(host.querySelector('[data-testid="side-menu"]')?.textContent).toContain('操作日志')
  })

  it('sends the typed filters, and omits the ones left empty', async () => {
    const api = backend()
    const { router, host } = mountApp('/audit/operate-logs')
    await settle(router)

    const input = host.querySelector<HTMLInputElement>('input[maxlength="64"]')!
    input.value = ' bo '
    input.dispatchEvent(new Event('input', { bubbles: true }))
    host.querySelector('form')!.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }))
    await settle(router)

    const last = api.called('GET', '/api/v1/audit/operate-logs').at(-1)!
    expect(last.url).toContain('username=bo')
    expect(last.url).not.toContain('success=')
    expect(last.url).not.toContain('opType=')
    expect(last.url).not.toContain('from=')
  })

  it('shows field changes in the detail drawer: masked values as given, restricted ones without any value', async () => {
    backend()
    const { router, host } = mountApp('/audit/operate-logs')
    await settle(router)

    host.querySelector<HTMLElement>('[data-testid="log-detail"]')!.click()
    await settle(router)

    const table = document.body.querySelector('[data-testid="changes-table"]')!
    expect(table).not.toBeNull()
    const text = table.textContent ?? ''
    expect(text).toContain('旧昵称')
    expect(text).toContain('新昵称')
    expect(text).toContain('al***om')
    expect(text).toContain('脱敏')
    expect(document.body.querySelectorAll('[data-testid="change-restricted"]')).toHaveLength(1)
    expect(text).toContain('空') // 备注从无到有
    expect(document.body.textContent).toContain('PUT /api/v1/system/users/11')
  })
})

describe('login log page', () => {
  it('lists successes and failures with a readable reason', async () => {
    const rows: LoginLogResp[] = [
      { id: '1', userId: '10', username: 'boss', success: true, failReason: null, clientIp: '1.2.3.4', userAgent: 'ua', traceId: 't1', createdAt: '2026-10-19T01:00:00' },
      { id: '2', userId: null, username: 'ghost', success: false, failReason: 'BAD_CREDENTIALS', clientIp: '5.6.7.8', userAgent: 'ua', traceId: 't2', createdAt: '2026-10-19T01:01:00' },
      { id: '3', userId: '11', username: 'alice', success: false, failReason: 'LOCKED', clientIp: '5.6.7.8', userAgent: 'ua', traceId: 't3', createdAt: '2026-10-19T01:02:00' },
    ]
    fakeBackend({
      'GET /api/v1/auth/me': () => me(['audit:login-log:list']),
      'GET /api/v1/audit/login-logs': () => page(rows),
    })
    const { router, host } = mountApp('/audit/login-logs')
    await settle(router)

    const text = host.textContent ?? ''
    expect(text).toContain('ghost')
    expect(text).toContain('用户名或密码错误')
    expect(text).toContain('账号已锁定')
    expect(text).toContain('成功')
  })
})

describe('access to the audit center', () => {
  it('does not even route to the audit center without the permission', async () => {
    const api = fakeBackend({ 'GET /api/v1/auth/me': () => me(['system:user:list']) })
    const { router, host } = mountApp('/audit/operate-logs')
    await settle(router)

    // 导航树只包含用户可达的菜单:没有权限的页面没有路由,表现为页面不存在(不暴露它的存在)
    expect(host.textContent).toContain('页面不存在')
    expect(api.called('GET', '/api/v1/audit/operate-logs')).toHaveLength(0)
  })

  it('shows only the menu entries the user may open', async () => {
    fakeBackend({
      'GET /api/v1/auth/me': () => me(['audit:login-log:list']),
      'GET /api/v1/audit/login-logs': () => page([]),
    })
    const { router, host } = mountApp('/audit/login-logs')
    await settle(router)

    const menu = host.querySelector('[data-testid="side-menu"]')?.textContent ?? ''
    expect(menu).toContain('登录日志')
    expect(menu).not.toContain('操作日志')
  })
})

describe('change history drawer', () => {
  const user: UserResp = {
    id: '11', deptId: '100', username: 'alice', nickname: 'Alice', email: null, mobile: null, avatar: null, status: 0,
    mustChangePassword: false, lockedUntil: null, lastLoginAt: null, lastLoginIp: null, remark: null,
    createdAt: '2026-10-18T00:00:00', roles: [],
  }

  function backend(permissions: string[]) {
    return fakeBackend({
      'GET /api/v1/auth/me': () => me(permissions),
      'GET /api/v1/system/users': () => ({ records: [user], total: 1, page: 1, size: 10 }),
      'GET /api/v1/system/depts': () => [],
      'GET /api/v1/system/roles/options': () => [],
      'GET /api/v1/audit/history': () =>
        page([
          log('9', { changes: [{ field: 'nickname', label: '昵称', old: 'A', new: 'Alice', level: 'INTERNAL' }] }),
          log('8', { action: '新增用户', opType: 1, changes: [{ field: 'username', label: '登录名', old: null, new: 'alice', level: 'PUBLIC' }] }),
        ]),
    })
  }

  const historyLinks = (host: HTMLElement) =>
    [...host.querySelectorAll<HTMLElement>('[data-testid="user-history"]')].filter((a) => a.style.display !== 'none')

  it('opens the history of exactly that object, newest first', async () => {
    const api = backend(['system:user:list', 'audit:history:view'])
    const { router, host } = mountApp('/system/users')
    await settle(router)

    expect(historyLinks(host)).toHaveLength(1)
    historyLinks(host)[0]!.click()
    await settle(router)

    const call = api.called('GET', '/api/v1/audit/history')[0]!
    expect(call.url).toContain('bizType=user')
    expect(call.url).toContain('bizId=11')
    const list = document.body.querySelector('[data-testid="history-list"]')!
    const text = list.textContent ?? ''
    expect(text.indexOf('修改用户')).toBeGreaterThanOrEqual(0)
    expect(text.indexOf('修改用户')).toBeLessThan(text.indexOf('新增用户'))
    expect(text).toContain('boss')
  })

  it('does not offer the history entry without the permission', async () => {
    const api = backend(['system:user:list'])
    const { router, host } = mountApp('/system/users')
    await settle(router)

    expect(historyLinks(host)).toHaveLength(0)
    expect(api.called('GET', '/api/v1/audit/history')).toHaveLength(0)
  })
})

describe('changes table', () => {
  it('never renders a value for restricted fields, even if one were present', () => {
    const wrapper = mount(ChangesTable, {
      props: {
        changes: [
          // 正常情况下后端不会给出值;即使给了,界面也不显示
          { field: 'password', label: '密码', old: 'SHOULD-NOT-SHOW', new: 'SHOULD-NOT-SHOW-EITHER', level: 'RESTRICTED' as const },
        ],
      },
    })
    expect(wrapper.text()).toContain('已变更')
    expect(wrapper.text()).not.toContain('SHOULD-NOT-SHOW')
  })
})

describe('toInstant', () => {
  it('converts local date-times to ISO instants and tolerates empty input', () => {
    expect(toInstant('2026-10-19T08:00:00')).toMatch(/^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d\.\d{3}Z$/)
    expect(toInstant(undefined)).toBeUndefined()
    expect(toInstant('')).toBeUndefined()
    expect(toInstant('not a date')).toBeUndefined()
  })
})
