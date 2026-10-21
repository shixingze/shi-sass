import type { JobLogResp, JobResp } from '@/api'
import { afterEach, describe, expect, it } from 'vitest'
import { fakeBackend, me, mountApp, settle, unmountApp } from './test-utils'

afterEach(unmountApp)

const typeInto = (input: HTMLInputElement, value: string) => {
  input.value = value
  input.dispatchEvent(new Event('input', { bubbles: true }))
}

const visibleLinks = (root: ParentNode, label: string) =>
  [...root.querySelectorAll<HTMLElement>('a')].filter((a) => a.textContent === label && a.style.display !== 'none')

const ALL = [
  'system:job:list', 'system:job:create', 'system:job:update', 'system:job:status', 'system:job:run', 'system:job:log',
  'system:job:delete',
]

const job = (overrides: Partial<JobResp> = {}): JobResp => ({
  id: '30', name: '清理临时文件', handler: 'job.log-cleanup', params: null, cronExpression: '0 30 3 * * *', status: 0,
  lockAtMostSeconds: 300, builtin: 0, remark: null, lastRunAt: null, lastStatus: null, lastDurationMs: null,
  nextRunAt: '2026-10-21T03:30:00', createdAt: '2026-10-19T00:00:00', updatedAt: '2026-10-19T00:00:00', ...overrides,
})
const builtin = job({
  id: '1', name: '租户到期扫描', handler: 'tenant.expiry-sweep', cronExpression: '0 * * * * *', builtin: 1,
  lastRunAt: '2026-10-20T00:00:00', lastStatus: 1, lastDurationMs: 12,
})

const META = {
  timezone: 'UTC',
  handlers: [
    { name: 'tenant.expiry-sweep', description: '租户到期后使其在线会话失效' },
    { name: 'job.log-cleanup', description: '清理超过保留期的任务执行日志' },
  ],
}

function backend(records: JobResp[], logs: JobLogResp[] = []) {
  return fakeBackend({
    'GET /api/v1/auth/me': () => me(ALL),
    'GET /api/v1/system/jobs': () => ({ records, total: records.length, page: 1, size: 10 }),
    'GET /api/v1/system/jobs/meta': () => META,
    'GET /api/v1/system/jobs/logs': () => ({ records: logs, total: logs.length, page: 1, size: 10 }),
    'POST /api/v1/system/jobs': () => job(),
    'PUT /api/v1/system/jobs/30': () => job(),
    'PUT /api/v1/system/jobs/30/status': () => job({ status: 1 }),
    'POST /api/v1/system/jobs/30/run': () => null,
  })
}

describe('job list', () => {
  it('marks built-in jobs and offers delete only for custom ones', async () => {
    backend([builtin, job()])
    const { router, host } = mountApp('/system/jobs')
    await settle(router)

    expect(host.textContent).toContain('租户到期扫描')
    expect(host.textContent).toContain('内置')
    expect(host.textContent).toContain('从未执行')
    expect(visibleLinks(host, '编辑')).toHaveLength(2)
    expect(visibleLinks(host, '删除')).toHaveLength(1)
  })

  it('has a navigation entry and route from the seeded menu', async () => {
    backend([job()])
    const { router, host } = mountApp('/dashboard')
    await settle(router)

    expect(host.textContent).toContain('定时任务')
    await router.push('/system/jobs')
    await settle(router)
    expect(router.currentRoute.value.path).toBe('/system/jobs')
  })

  it('disables a job through the status endpoint', async () => {
    const api = backend([job()])
    const { router, host } = mountApp('/system/jobs')
    await settle(router)

    host.querySelector<HTMLElement>('[data-testid="job-status"]')!.click()
    await settle(router)

    expect(api.called('PUT', '/api/v1/system/jobs/30/status')[0]?.body).toEqual({ status: 1 })
  })

  it('runs a job only after the confirmation', async () => {
    const api = backend([job()])
    const { router, host } = mountApp('/system/jobs')
    await settle(router)

    host.querySelector<HTMLElement>('[data-testid="job-run"]')!.click()
    await settle(router)
    expect(api.called('POST', '/api/v1/system/jobs/30/run')).toHaveLength(0)

    document.body.querySelector<HTMLElement>('.ant-popover .ant-btn-primary')!.click()
    await settle(router)
    expect(api.called('POST', '/api/v1/system/jobs/30/run')).toHaveLength(1)
  })
})

describe('job form', () => {
  const inputByPlaceholder = (placeholder: string) =>
    document.body.querySelector<HTMLInputElement>(`.ant-modal input[placeholder="${placeholder}"]`)!

  it('creates a job from a registered handler with trimmed fields and no empty params', async () => {
    const api = backend([])
    const { router, host } = mountApp('/system/jobs')
    await settle(router)

    host.querySelector<HTMLElement>('[data-testid="job-create"]')!.click()
    await settle(router)
    typeInto(inputByPlaceholder('任务名称'), '  每日清理  ')
    typeInto(inputByPlaceholder('0 0 3 * * *'), ' 0 0 4 * * * ')

    document.body.querySelector('.ant-modal .ant-select-selector')!.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
    await settle(router)
    const options = [...document.body.querySelectorAll<HTMLElement>('.ant-select-item-option')]
    expect(options.map((o) => o.textContent?.trim())).toEqual(['tenant.expiry-sweep', 'job.log-cleanup'])
    options[1]!.click()
    await settle(router)
    expect(document.body.querySelector('.ant-modal')!.textContent).toContain('清理超过保留期的任务执行日志')

    document.body.querySelector<HTMLElement>('.ant-modal .ant-btn-primary')!.click()
    await settle(router)

    const body = api.called('POST', '/api/v1/system/jobs')[0]?.body as Record<string, unknown>
    expect(body).toMatchObject({ name: '每日清理', handler: 'job.log-cleanup', cronExpression: '0 0 4 * * *', lockAtMostSeconds: 300 })
    expect(body).not.toHaveProperty('params')
    expect(body).not.toHaveProperty('remark')
  })

  it('refuses to submit without a handler and shows the timezone hint', async () => {
    const api = backend([])
    const { router, host } = mountApp('/system/jobs')
    await settle(router)

    host.querySelector<HTMLElement>('[data-testid="job-create"]')!.click()
    await settle(router)
    expect(document.body.querySelector('.ant-modal')!.textContent).toContain('按 UTC 时区解释')
    typeInto(inputByPlaceholder('任务名称'), 'x')
    typeInto(inputByPlaceholder('0 0 3 * * *'), '0 0 4 * * *')
    document.body.querySelector<HTMLElement>('.ant-modal .ant-btn-primary')!.click()
    await settle(router)

    expect(api.called('POST', '/api/v1/system/jobs')).toHaveLength(0)
  })

  it('edits cron and params but never submits or enables changing the handler', async () => {
    const api = backend([job({ params: '30' })])
    const { router, host } = mountApp('/system/jobs')
    await settle(router)

    host.querySelector<HTMLElement>('[data-testid="job-edit"]')!.click()
    await settle(router)
    expect(document.body.querySelector('.ant-modal .ant-select-disabled')).not.toBeNull()
    expect(document.body.querySelector('.ant-modal')!.textContent).toContain('创建后不可修改')

    typeInto(inputByPlaceholder('0 0 3 * * *'), '0 0 5 * * *')
    document.body.querySelector<HTMLElement>('.ant-modal .ant-btn-primary')!.click()
    await settle(router)

    const body = api.called('PUT', '/api/v1/system/jobs/30')[0]?.body as Record<string, unknown>
    expect(body).toMatchObject({ name: '清理临时文件', params: '30', cronExpression: '0 0 5 * * *', lockAtMostSeconds: 300 })
    expect(body).not.toHaveProperty('handler')
  })
})

describe('job logs', () => {
  const entry = (overrides: Partial<JobLogResp> = {}): JobLogResp => ({
    id: '900', jobId: '30', jobName: '清理临时文件', handler: 'job.log-cleanup', triggerType: 2, status: 2,
    startedAt: '2026-10-20T01:00:00', finishedAt: '2026-10-20T01:00:02', durationMs: 2300,
    message: 'IllegalStateException: 磁盘已满', node: 'node-a', triggeredBy: '10', ...overrides,
  })

  it('opens the logs of one job and shows result, duration and failure reason', async () => {
    const api = backend([job()], [entry(), entry({ id: '901', status: 1, message: null, triggerType: 1, durationMs: 40 })])
    const { router, host } = mountApp('/system/jobs')
    await settle(router)

    host.querySelector<HTMLElement>('[data-testid="job-logs"]')!.click()
    await settle(router)

    expect(api.called('GET', '/api/v1/system/jobs/logs')[0]?.url).toContain('jobId=30')
    const drawer = document.body.querySelector('.ant-drawer')!
    expect(drawer.textContent).toContain('执行日志:清理临时文件')
    expect(drawer.textContent).toContain('磁盘已满')
    expect(drawer.textContent).toContain('失败')
    expect(drawer.textContent).toContain('成功')
    expect(drawer.textContent).toContain('2.3 s')
    expect(drawer.textContent).toContain('40 ms')
    expect(drawer.textContent).toContain('手动')
    expect(drawer.textContent).toContain('定时')
  })

  it('shows all jobs when opened from the toolbar', async () => {
    const api = backend([job()], [entry()])
    const { router, host } = mountApp('/system/jobs')
    await settle(router)

    host.querySelector<HTMLElement>('[data-testid="job-all-logs"]')!.click()
    await settle(router)

    expect(api.called('GET', '/api/v1/system/jobs/logs')[0]?.url).not.toContain('jobId')
    expect(document.body.querySelector('.ant-drawer')!.textContent).toContain('全部执行日志')
  })
})
