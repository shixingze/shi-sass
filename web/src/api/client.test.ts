import { describe, expect, it, vi } from 'vitest'
import { ApiError, ErrorCodes, createApiClient, toQuery } from './client'

function jsonResponse(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}

const ok = (data: unknown = null) => jsonResponse(200, { code: 0, message: 'ok', data })

describe('system admin endpoints', () => {
  const okJson = () => Promise.resolve(ok({ records: [], total: 0, page: 1, size: 10 }))

  it('builds query strings and drops empty parameters', () => {
    expect(toQuery({ keyword: '张三', status: 0, deptId: undefined, page: 2, size: '' })).toBe(
      '?keyword=%E5%BC%A0%E4%B8%89&status=0&page=2',
    )
    expect(toQuery({})).toBe('')
  })

  it('pages users with filters and keeps ids as strings', async () => {
    const fetchImpl = vi.fn().mockImplementation(okJson)
    await createApiClient({ fetchImpl }).users.page({ keyword: 'a b', deptId: '8101', page: 3, size: 20 })
    expect(fetchImpl.mock.calls[0]?.[0]).toBe('/api/v1/system/users?keyword=a+b&deptId=8101&page=3&size=20')
  })

  it('sends the right verbs and bodies for user, role, config and dictionary writes', async () => {
    const fetchImpl = vi.fn().mockImplementation(() => Promise.resolve(ok({})))
    const client = createApiClient({ fetchImpl, cookieReader: () => 'XSRF-TOKEN=t' })

    await client.users.setStatus('7', 1)
    await client.users.resetPassword('7')
    await client.users.resetPassword('7', 'Another-Passw0rd')
    await client.users.assignRoles('7', ['1', '2'])
    await client.roles.assignMenus('9', ['1001'])
    await client.roles.assignDataScope('9', 5, ['100'])
    await client.configs.update('3', { configValue: '******' })
    await client.dicts.listData('sys_common_status')

    const calls = (fetchImpl.mock.calls as [string, RequestInit][]).map(([url, init]) => [init.method, url, init.body])
    expect(calls).toEqual([
      ['PUT', '/api/v1/system/users/7/status', '{"status":1}'],
      ['POST', '/api/v1/system/users/7/reset-password', '{}'],
      ['POST', '/api/v1/system/users/7/reset-password', '{"newPassword":"Another-Passw0rd"}'],
      ['PUT', '/api/v1/system/users/7/roles', '{"roleIds":["1","2"]}'],
      ['PUT', '/api/v1/system/roles/9/menus', '{"menuIds":["1001"]}'],
      ['PUT', '/api/v1/system/roles/9/data-scope', '{"dataScope":5,"deptIds":["100"]}'],
      ['PUT', '/api/v1/system/configs/3', '{"configValue":"******"}'],
      ['GET', '/api/v1/system/dict-data?dictType=sys_common_status', undefined],
    ])
  })
})

describe('permission refresh notification', () => {
  const withHeader = (status: number, body: unknown) =>
    new Response(JSON.stringify(body), {
      status,
      headers: { 'Content-Type': 'application/json', 'X-Permission-Refreshed': 'true' },
    })

  it('notifies on successful and on rejected responses when the server reloaded the permissions', async () => {
    const onPermissionRefreshed = vi.fn()
    const fetchImpl = vi
      .fn()
      .mockResolvedValueOnce(withHeader(200, { code: 0, message: 'ok', data: [] }))
      .mockResolvedValueOnce(withHeader(403, { code: ErrorCodes.FORBIDDEN, message: '没有权限执行该操作' }))
    const client = createApiClient({ fetchImpl, onPermissionRefreshed })

    await client.depts.list()
    expect(onPermissionRefreshed).toHaveBeenCalledTimes(1)
    await expect(client.depts.list()).rejects.toMatchObject({ code: ErrorCodes.FORBIDDEN })
    expect(onPermissionRefreshed).toHaveBeenCalledTimes(2)
  })

  it('stays quiet for ordinary responses', async () => {
    const onPermissionRefreshed = vi.fn()
    const fetchImpl = vi.fn().mockImplementation(() => Promise.resolve(ok([])))
    await createApiClient({ fetchImpl, onPermissionRefreshed }).depts.list()
    expect(onPermissionRefreshed).not.toHaveBeenCalled()
  })
})

describe('api client', () => {
  it('unwraps data and keeps Long ids as strings', async () => {
    const fetchImpl = vi.fn().mockResolvedValue(
      ok([{ id: '1850000000000000001', name: '总部' }]),
    )
    const client = createApiClient({ fetchImpl })
    const depts = await client.depts.list()
    expect(depts[0]?.id).toBe('1850000000000000001')
    expect(typeof depts[0]?.id).toBe('string')
  })

  it('sends the CSRF token on writes only, and includes credentials', async () => {
    // 每次调用返回新的 Response(同一个 Response 的 body 只能读取一次)
    const fetchImpl = vi.fn().mockImplementation(() => Promise.resolve(ok()))
    const client = createApiClient({
      fetchImpl,
      cookieReader: () => 'a=1; XSRF-TOKEN=abc%3D; b=2',
    })

    await client.depts.remove('9')
    await client.depts.list()

    const [, writeInit] = fetchImpl.mock.calls[0] as [string, RequestInit]
    const [, readInit] = fetchImpl.mock.calls[1] as [string, RequestInit]
    expect((writeInit.headers as Record<string, string>)['X-XSRF-TOKEN']).toBe('abc=')
    expect((readInit.headers as Record<string, string>)['X-XSRF-TOKEN']).toBeUndefined()
    expect(writeInit.credentials).toBe('include')
  })

  it('maps error bodies to ApiError with code, status and traceId', async () => {
    const fetchImpl = vi.fn().mockResolvedValue(
      jsonResponse(409, { code: 1002, message: '数据已存在', traceId: 'trace-1' }),
    )
    const client = createApiClient({ fetchImpl })
    const error = await client.depts.create({ parentId: '100', name: 'x' }).catch((e: unknown) => e)
    expect(error).toBeInstanceOf(ApiError)
    expect(error).toMatchObject({ code: 1002, status: 409, traceId: 'trace-1', message: '数据已存在' })
  })

  it('reports unparsable responses', async () => {
    const fetchImpl = vi.fn().mockResolvedValue(new Response('<html>bad gateway</html>', { status: 502 }))
    const client = createApiClient({ fetchImpl })
    await expect(client.depts.list()).rejects.toMatchObject({ code: -1, status: 502 })
  })

  it('login fetches a CSRF cookie first when there is none, then posts the credentials', async () => {
    let cookie = ''
    const fetchImpl = vi.fn().mockImplementation((url: string) => {
      if (url.endsWith('/api/v1/auth/csrf')) cookie = 'XSRF-TOKEN=t1'
      return Promise.resolve(ok({ userId: '1', username: 'admin', permissions: [] }))
    })
    const client = createApiClient({ fetchImpl, cookieReader: () => cookie })

    await client.auth.login({ tenantCode: 'platform', username: 'admin', password: 'x' })

    expect(fetchImpl.mock.calls.map((c) => c[0])).toEqual([
      '/api/v1/auth/csrf',
      '/api/v1/auth/login',
    ])
    const [, loginInit] = fetchImpl.mock.calls[1] as [string, RequestInit]
    expect((loginInit.headers as Record<string, string>)['X-XSRF-TOKEN']).toBe('t1')
  })

  it('login does not call /csrf when the cookie already exists', async () => {
    const fetchImpl = vi.fn().mockImplementation(() => Promise.resolve(ok({})))
    const client = createApiClient({ fetchImpl, cookieReader: () => 'XSRF-TOKEN=t1' })
    await client.auth.login({ tenantCode: 'p', username: 'a', password: 'b' })
    expect(fetchImpl).toHaveBeenCalledTimes(1)
  })

  it('invokes onUnauthorized only for an expired session, not for a failed login', async () => {
    const onUnauthorized = vi.fn()
    const expired = vi.fn().mockResolvedValue(jsonResponse(401, { code: ErrorCodes.UNAUTHORIZED, message: '未登录' }))
    await createApiClient({ fetchImpl: expired, onUnauthorized }).auth.me().catch(() => undefined)
    expect(onUnauthorized).toHaveBeenCalledTimes(1)

    const badLogin = vi.fn().mockResolvedValue(jsonResponse(401, { code: ErrorCodes.LOGIN_FAILED, message: '错误' }))
    await createApiClient({ fetchImpl: badLogin, onUnauthorized, cookieReader: () => 'XSRF-TOKEN=t' })
      .auth.login({ tenantCode: 'p', username: 'a', password: 'b' })
      .catch(() => undefined)
    expect(onUnauthorized).toHaveBeenCalledTimes(1)
  })
})

describe('file endpoints', () => {
  it('uploads multipart with the csrf header and without a manual content type', async () => {
    const fetchImpl = vi.fn().mockResolvedValue(ok({ id: '1' }))
    const client = createApiClient({ fetchImpl, cookieReader: () => 'XSRF-TOKEN=t' })
    const file = new File([new Uint8Array([1, 2, 3])], 'logo.png', { type: 'image/png' })

    await client.files.upload(file, { bizType: 'avatar' })

    const [url, init] = fetchImpl.mock.calls[0] as [string, RequestInit]
    expect(url).toBe('/api/v1/system/files')
    expect(init.method).toBe('POST')
    const headers = init.headers as Record<string, string>
    expect(headers['X-XSRF-TOKEN']).toBe('t')
    expect(headers['Content-Type']).toBeUndefined()
    const form = init.body as FormData
    expect(form.get('file')).toBeInstanceOf(File)
    expect(form.get('bizType')).toBe('avatar')
  })

  it('builds download and preview urls', () => {
    const client = createApiClient()
    expect(client.files.contentUrl('7')).toBe('/api/v1/system/files/7/content')
    expect(client.files.contentUrl('7', true)).toBe('/api/v1/system/files/7/content?inline=true')
  })

  it('sends the file page query and drops empty filters', async () => {
    const fetchImpl = vi.fn().mockResolvedValue(ok({ records: [], total: 0, page: 1, size: 10 }))
    await createApiClient({ fetchImpl }).files.page({ keyword: '报告', bizType: '', page: 1, size: 10 })
    expect(fetchImpl.mock.calls[0]?.[0]).toBe('/api/v1/system/files?keyword=%E6%8A%A5%E5%91%8A&page=1&size=10')
  })
})

describe('profile and avatar endpoints', () => {
  it('uploads the avatar as multipart and builds a versioned url', async () => {
    const fetchImpl = vi.fn().mockResolvedValue(ok({ avatar: '9' }))
    const client = createApiClient({ fetchImpl, cookieReader: () => 'XSRF-TOKEN=t' })
    const file = new File([new Uint8Array([1, 2])], 'a.png', { type: 'image/png' })

    await client.auth.uploadAvatar(file)

    const [url, init] = fetchImpl.mock.calls[0] as [string, RequestInit]
    expect(url).toBe('/api/v1/auth/avatar')
    expect((init.headers as Record<string, string>)['X-XSRF-TOKEN']).toBe('t')
    expect((init.body as FormData).get('file')).toBeInstanceOf(File)
    expect(client.auth.avatarUrl('9')).toBe('/api/v1/auth/avatar?v=9')
    expect(client.auth.avatarUrl()).toBe('/api/v1/auth/avatar')
  })

  it('removes the avatar with DELETE', async () => {
    const fetchImpl = vi.fn().mockResolvedValue(ok({ avatar: null }))
    await createApiClient({ fetchImpl, cookieReader: () => 'XSRF-TOKEN=t' }).auth.removeAvatar()

    const [url, init] = fetchImpl.mock.calls[0] as [string, RequestInit]
    expect(url).toBe('/api/v1/auth/avatar')
    expect(init.method).toBe('DELETE')
  })
})
