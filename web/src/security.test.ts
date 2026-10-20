import type { SecurityCheckReport, UserResp } from '@/api'
import { afterEach, describe, expect, it } from 'vitest'
import { fail, fakeBackend, me, mountApp, settle, unmountApp } from './test-utils'

afterEach(unmountApp)

const report = (overrides: Partial<SecurityCheckReport> = {}): SecurityCheckReport => ({
  ranAt: '2026-10-19T08:00:00Z',
  durationMs: 12,
  production: true,
  summary: { total: 3, passed: 1, warned: 1, failed: 1 },
  items: [
    { id: 'https', title: 'HTTPS', severity: 'CRITICAL', status: 'FAIL', message: '应用没有启用 TLS', advice: '放在反向代理之后' },
    { id: 'redis-auth', title: 'Redis 认证', severity: 'MEDIUM', status: 'WARN', message: 'Redis 没有设置口令', advice: '设置 SHI_REDIS_PASSWORD' },
    { id: 'api-docs', title: 'API 文档暴露', severity: 'MEDIUM', status: 'PASS', message: 'API 文档需要登录才能访问', advice: null },
  ],
  ...overrides,
})

describe('security check page', () => {
  it('shows the summary and each check with its status, severity and advice, in the order given', async () => {
    const api = fakeBackend({
      'GET /api/v1/auth/me': () => me(['system:security-check:view']),
      'GET /api/v1/system/security-check': () => report(),
    })
    const { router, host } = mountApp('/system/security-check')
    await settle(router)

    expect(api.called('GET', '/api/v1/system/security-check')).toHaveLength(1)
    const summary = host.querySelector('[data-testid="check-summary"]')!.textContent!
    expect(summary).toContain('失败 1')
    expect(summary).toContain('警告 1')
    expect(summary).toContain('通过 1')
    expect(summary).toContain('共 3 项')

    const rows = [...host.querySelectorAll('[data-testid="check-table"] tbody tr')].map((r) => r.textContent!)
    expect(rows).toHaveLength(3)
    expect(rows[0]).toContain('HTTPS')
    expect(rows[0]).toContain('失败')
    expect(rows[0]).toContain('严重')
    expect(rows[0]).toContain('放在反向代理之后')
    expect(rows[1]).toContain('警告')
    expect(rows[2]).toContain('通过')
    expect(host.querySelector('[data-testid="check-nonprod"]')).toBeNull()
    expect(host.querySelector('[data-testid="side-menu"]')?.textContent).toContain('安全体检')
  })

  it('explains that a non-production run is lenient', async () => {
    fakeBackend({
      'GET /api/v1/auth/me': () => me(['system:security-check:view']),
      'GET /api/v1/system/security-check': () => report({ production: false }),
    })
    const { router, host } = mountApp('/system/security-check')
    await settle(router)

    expect(host.querySelector('[data-testid="check-nonprod"]')!.textContent).toContain('不是生产环境')
  })

  it('runs the check again on demand', async () => {
    const api = fakeBackend({
      'GET /api/v1/auth/me': () => me(['system:security-check:view']),
      'GET /api/v1/system/security-check': () => report(),
    })
    const { router, host } = mountApp('/system/security-check')
    await settle(router)

    host.querySelector<HTMLElement>('[data-testid="check-run"]')!.click()
    await settle(router)

    expect(api.called('GET', '/api/v1/system/security-check')).toHaveLength(2)
  })

  it('is not reachable without the permission', async () => {
    const api = fakeBackend({ 'GET /api/v1/auth/me': () => me(['system:user:list']) })
    const { router, host } = mountApp('/system/security-check')
    await settle(router)

    expect(host.textContent).toContain('页面不存在')
    expect(api.called('GET', '/api/v1/system/security-check')).toHaveLength(0)
  })

  it('reports a failed run instead of showing a stale or empty report', async () => {
    fakeBackend({
      'GET /api/v1/auth/me': () => me(['system:security-check:view']),
      'GET /api/v1/system/security-check': () => fail(500, 1999, '服务内部错误'),
    })
    const { router, host } = mountApp('/system/security-check')
    await settle(router)

    expect(host.querySelector('[data-testid="check-table"]')).toBeNull()
    expect(document.body.textContent).toContain('服务内部错误')
  })
})

describe('editing a user whose contact details are masked', () => {
  const user: UserResp = {
    id: '11', deptId: '100', username: 'alice', nickname: 'Alice', email: 'a***@example.com', mobile: '138****5678',
    avatar: null, status: 0, mustChangePassword: false, lockedUntil: null, lastLoginAt: null, lastLoginIp: null,
    remark: null, createdAt: '2026-10-18T00:00:00', roles: [],
  }

  function backend(permissions: string[]) {
    return fakeBackend({
      'GET /api/v1/auth/me': () => me(permissions),
      'GET /api/v1/system/users': () => ({ records: [user], total: 1, page: 1, size: 10 }),
      'GET /api/v1/system/depts': () => [{ id: '100', parentId: '0', name: '总部', sort: 0, leaderId: null, status: 0, createdAt: '' }],
      'GET /api/v1/system/roles/options': () => [],
      'PUT /api/v1/system/users/11': () => user,
      'GET /api/v1/system/users/11/sensitive': () => ({ id: '11', email: 'alice@example.com', mobile: '13812345678' }),
    })
  }

  const link = (label: string) =>
    [...document.body.querySelectorAll<HTMLElement>('a')].find((a) => a.textContent === label && a.style.display !== 'none')

  async function openEditor(router: Parameters<typeof settle>[0]) {
    link('编辑')!.click()
    await settle(router)
  }

  const input = (placeholder: string) => document.body.querySelector<HTMLInputElement>(`input[placeholder="${placeholder}"]`)!

  function type(el: HTMLInputElement, value: string) {
    el.value = value
    el.dispatchEvent(new Event('input', { bubbles: true }))
  }

  async function save(router: Parameters<typeof settle>[0]) {
    document.body.querySelector<HTMLElement>('.ant-modal-footer .ant-btn-primary')!.click()
    await settle(router)
  }

  it('never submits the masked values back unless the user changed them', async () => {
    const api = backend(['system:user:list', 'system:user:update'])
    const { router } = mountApp('/system/users')
    await settle(router)
    await openEditor(router)

    expect(input('邮箱').value).toBe('a***@example.com')
    type(input('姓名'), 'Alice B')
    await save(router)

    const body = api.called('PUT', '/api/v1/system/users/11')[0]!.body as Record<string, unknown>
    expect(body.nickname).toBe('Alice B')
    expect('email' in body).toBe(false)
    expect('mobile' in body).toBe(false)
  })

  it('submits a contact detail the user actually changed, or cleared', async () => {
    const api = backend(['system:user:list', 'system:user:update'])
    const { router } = mountApp('/system/users')
    await settle(router)
    await openEditor(router)

    type(input('邮箱'), 'new@example.com')
    type(input('手机号'), '')
    await save(router)

    const body = api.called('PUT', '/api/v1/system/users/11')[0]!.body as Record<string, unknown>
    expect(body.email).toBe('new@example.com')
    expect(body.mobile).toBe('')
  })

  it('offers the plaintext only to holders of data:unmask', async () => {
    backend(['system:user:list', 'system:user:update'])
    const { router } = mountApp('/system/users')
    await settle(router)
    await openEditor(router)

    expect(document.body.querySelector('[data-testid="user-reveal"]')).toBeNull()
  })

  it('reveals the plaintext on request, and then compares against it', async () => {
    const api = backend(['system:user:list', 'system:user:update', 'data:unmask'])
    const { router } = mountApp('/system/users')
    await settle(router)
    await openEditor(router)

    document.body.querySelector<HTMLElement>('[data-testid="user-reveal"]')!.click()
    await settle(router)

    expect(api.called('GET', '/api/v1/system/users/11/sensitive')).toHaveLength(1)
    expect(input('邮箱').value).toBe('alice@example.com')
    expect(input('手机号').value).toBe('13812345678')

    // 看了明文但没改:仍然不提交联系方式
    type(input('姓名'), 'Alice C')
    await save(router)
    let body = api.called('PUT', '/api/v1/system/users/11')[0]!.body as Record<string, unknown>
    expect('email' in body).toBe(false)
    expect('mobile' in body).toBe(false)

    // 改了明文里的手机号:提交
    await openEditor(router)
    document.body.querySelector<HTMLElement>('[data-testid="user-reveal"]')!.click()
    await settle(router)
    type(input('手机号'), '13900000000')
    await save(router)
    body = api.called('PUT', '/api/v1/system/users/11')[1]!.body as Record<string, unknown>
    expect(body.mobile).toBe('13900000000')
    expect('email' in body).toBe(false)
  })

  it('does not overwrite what the user is typing when the plaintext arrives', async () => {
    backend(['system:user:list', 'system:user:update', 'data:unmask'])
    const { router } = mountApp('/system/users')
    await settle(router)
    await openEditor(router)

    type(input('邮箱'), 'typing@example.com')
    document.body.querySelector<HTMLElement>('[data-testid="user-reveal"]')!.click()
    await settle(router)

    expect(input('邮箱').value).toBe('typing@example.com')
    expect(input('手机号').value).toBe('13812345678')
  })
})
