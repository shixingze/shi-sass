import { ErrorCodes, type DeptResp, type MeResp } from '@/api'
import { afterEach, describe, expect, it } from 'vitest'
import { fail, fakeBackend, me, mountApp, settle, unmountApp } from './test-utils'

const dept: DeptResp = {
  id: '1850000000000000001',
  parentId: '0',
  name: '研发部',
  sort: 1,
  leaderId: null,
  status: 0,
  createdAt: '2026-10-18T00:00:00',
}

interface State {
  me: MeResp | null
  loginResult?: MeResp
  loginError?: boolean
  depts?: DeptResp[]
}

/** 内存里的假后端:state.me 为 null 表示未登录。 */
function backend(state: State) {
  return fakeBackend({
    'GET /api/v1/auth/csrf': () => null,
    'GET /api/v1/auth/tenants': () => [{ code: 'platform', name: '平台' }],
    'GET /api/v1/auth/me': () => state.me ?? fail(401, ErrorCodes.UNAUTHORIZED, '未登录'),
    'POST /api/v1/auth/login': () => {
      if (state.loginError) return fail(401, ErrorCodes.LOGIN_FAILED, '租户、用户名或密码错误')
      state.me = state.loginResult ?? me([])
      return state.me
    },
    'POST /api/v1/auth/logout': () => {
      state.me = null
      return null
    },
    'POST /api/v1/auth/password': () => {
      if (state.me) state.me = { ...state.me, mustChangePassword: false }
      return null
    },
    'GET /api/v1/auth/profile': () => profileOf(state),
    'PUT /api/v1/auth/profile': (call) => {
      const body = call.body as { nickname?: string }
      if (state.me && body.nickname) state.me = { ...state.me, nickname: body.nickname }
      return profileOf(state)
    },
    'GET /api/v1/system/depts': () => state.depts ?? [],
  })
}

/** 个人资料:联系方式固定返回脱敏值,用来验证"原样回传不覆盖真实值"的前端行为。 */
function profileOf(state: State) {
  return {
    userId: state.me?.userId ?? '10',
    username: state.me?.username ?? 'boss',
    nickname: state.me?.nickname ?? '管理员',
    avatar: state.me?.avatar ?? null,
    email: 'b***@example.com',
    mobile: '138****8000',
    tenantName: '平台',
    deptName: '平台总部',
    lastLoginAt: '2026-10-20T02:00:00',
  }
}

/**
 * 按占位符找输入框。登录页的"用户名/密码"输入框的占位符是展示文案(会随设计改动),
 * 所以这两个用 autocomplete 属性定位——它是稳定的语义标记。
 */
const FIELD_SELECTORS: Record<string, string> = {
  用户名: 'input[autocomplete="username"]',
  密码: 'input[autocomplete="current-password"]',
}

function typeInto(host: HTMLElement, label: string, value: string) {
  const selector = FIELD_SELECTORS[label] ?? `input[placeholder="${label}"]`
  const input = host.querySelector<HTMLInputElement>(selector)
  expect(input, `找不到输入框:${label}`).not.toBeNull()
  input!.value = value
  input!.dispatchEvent(new Event('input', { bubbles: true }))
}

/**
 * 提交当前页面的表单:登录页的"登录"是普通按钮(不是 form 的 submit),直接点它;
 * 其他页面(如修改密码)用的是 Form 的 @finish,派发 submit 事件即可。
 */
function submitForm(host: HTMLElement) {
  const loginButton = host.querySelector<HTMLButtonElement>('[data-testid="login-submit"]')
  if (loginButton) {
    loginButton.click()
    return
  }
  const form = host.querySelector('form')
  expect(form, '页面上找不到表单').not.toBeNull()
  form!.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }))
}

afterEach(() => {
  unmountApp()
  // 登录页会从 localStorage 恢复"记住的租户",测试之间要清干净
  try {
    localStorage.clear()
  } catch {
    /* ignore */
  }
})

describe('authentication guard', () => {
  it('sends anonymous users to the login page and remembers where they were going', async () => {
    backend({ me: null })
    const { router, host } = mountApp('/system/depts')
    await settle(router)

    expect(router.currentRoute.value.path).toBe('/login')
    expect(router.currentRoute.value.query.redirect).toBe('/system/depts')
    expect(host.querySelector('[data-testid="login-submit"]')).not.toBeNull()
  })

  it('signs in with the form and returns to the page that was requested', async () => {
    const api = backend({ me: null, loginResult: me(['system:dept:list']), depts: [dept] })
    const { router, host } = mountApp('/system/depts')
    await settle(router)

    typeInto(host, '用户名', 'admin')
    typeInto(host, '密码', 'Str0ng-Passw0rd')
    submitForm(host)
    await settle(router)

    expect(api.called('POST', '/api/v1/auth/login')[0]?.body).toEqual({
      tenantCode: 'platform',
      username: 'admin',
      password: 'Str0ng-Passw0rd',
    })
    expect(router.currentRoute.value.path).toBe('/system/depts')
    expect(host.textContent).toContain('研发部')
    expect(host.querySelector('[data-testid="user-name"]')?.textContent).toContain('管理员')
  })

  it('shows the server message on a failed login and clears the password field', async () => {
    backend({ me: null, loginError: true })
    const { router, host } = mountApp('/login')
    await settle(router)

    typeInto(host, '用户名', 'admin')
    typeInto(host, '密码', 'wrong-password')
    submitForm(host)
    await settle(router)

    expect(router.currentRoute.value.path).toBe('/login')
    expect(host.querySelector('[data-testid="login-error"]')?.textContent).toContain('租户、用户名或密码错误')
    expect(host.querySelector<HTMLInputElement>('input[autocomplete="current-password"]')!.value).toBe('')
  })

  it('never follows an external redirect target after login', async () => {
    backend({ me: null, loginResult: me([]) })
    const { router, host } = mountApp('/login?redirect=//evil.example')
    await settle(router)

    typeInto(host, '用户名', 'admin')
    typeInto(host, '密码', 'Str0ng-Passw0rd')
    submitForm(host)
    await settle(router)

    expect(router.currentRoute.value.path).toBe('/dashboard')
  })

  it('drops the previous account\'s tabs after logging in again', async () => {
    // 先用有角色管理权限的账号打开一个页面,留下"角色管理"标签
    const state: State = { me: me(['system:role:list']) }
    const api = backend(state)
    const { router, host } = mountApp('/system/roles')
    await settle(router)
    expect(host.textContent).toContain('角色管理')

    // 退出登录,再用另一个(只有概览的)账号登录
    host.querySelector<HTMLButtonElement>('[data-testid="user-area"]')!.click()
    await settle(router)
    host.querySelector<HTMLButtonElement>('[data-testid="logout"]')!.click()
    await settle(router)
    expect(router.currentRoute.value.path).toBe('/login')

    state.loginResult = me([])
    typeInto(host, '用户名', 'other')
    typeInto(host, '密码', 'Str0ng-Passw0rd')
    submitForm(host)
    await settle(router)

    expect(api.called('POST', '/api/v1/auth/login')).toHaveLength(1)
    expect(router.currentRoute.value.path).toBe('/dashboard')
    // 标签栏里不该再有上一个账号打开过的页面
    expect([...host.querySelectorAll('.shi-tab')].map((t) => t.textContent)).not.toContain('角色管理')
  })

  it('keeps users who must change their password on the change-password page', async () => {
    const api = backend({ me: me(['system:dept:list'], { mustChangePassword: true }) })
    const { router, host } = mountApp('/system/depts')
    await settle(router)
    expect(router.currentRoute.value.path).toBe('/change-password')

    await router.push('/dashboard')
    await settle(router)
    expect(router.currentRoute.value.path).toBe('/change-password')

    typeInto(host, '原密码', 'InitAdmin-2026a')
    typeInto(host, '新密码', 'Str0ng-Passw0rd')
    typeInto(host, '再次输入新密码', 'Str0ng-Passw0rd')
    submitForm(host)
    await settle(router)

    expect(api.called('POST', '/api/v1/auth/password')[0]?.body).toEqual({
      oldPassword: 'InitAdmin-2026a',
      newPassword: 'Str0ng-Passw0rd',
    })
    expect(router.currentRoute.value.path).toBe('/dashboard')
  })

  it('rejects mismatching confirmation without calling the server', async () => {
    const api = backend({ me: me([]) })
    const { router, host } = mountApp('/change-password')
    await settle(router)

    typeInto(host, '原密码', 'old-password-1')
    typeInto(host, '新密码', 'Str0ng-Passw0rd')
    typeInto(host, '再次输入新密码', 'Different-Passw0rd')
    submitForm(host)
    await settle(router)

    expect(api.called('POST', '/api/v1/auth/password')).toHaveLength(0)
    expect(host.querySelector('[data-testid="change-password-error"]')?.textContent).toContain('不一致')
  })

  it('logs out, clears the state and goes back to the login page', async () => {
    const api = backend({ me: me([]) })
    const { router, host } = mountApp('/dashboard')
    await settle(router)

    host.querySelector<HTMLButtonElement>('[data-testid="user-area"]')!.click()
    await settle(router)
    host.querySelector<HTMLButtonElement>('[data-testid="logout"]')!.click()
    await settle(router)

    expect(api.called('POST', '/api/v1/auth/logout')).toHaveLength(1)
    expect(router.currentRoute.value.path).toBe('/login')
  })

  it('returns to the login page when the server reports an expired session', async () => {
    fakeBackend({
      'GET /api/v1/auth/me': () => me(['system:dept:list']),
      'GET /api/v1/system/depts': () => fail(401, ErrorCodes.UNAUTHORIZED, '未登录或会话已失效'),
    })
    const { router } = mountApp('/system/depts')
    await settle(router)

    expect(router.currentRoute.value.path).toBe('/login')
    expect(router.currentRoute.value.query.redirect).toBe('/system/depts')
  })
})

describe('permissions in the UI', () => {
  it('hides menu entries and blocks routes the user has no permission for', async () => {
    backend({ me: me([]) })
    const { router, host } = mountApp('/dashboard')
    await settle(router)
    expect(host.querySelector('[data-testid="side-menu"]')?.textContent).not.toContain('部门管理')

    await router.push('/system/depts')
    await settle(router)
    // 没有权限的页面没有路由(导航树里没有它),表现为页面不存在
    expect(host.textContent).toContain('页面不存在')
  })

  it('shows the menu entry when the permission is granted', async () => {
    backend({ me: me(['system:dept:list']) })
    const { router, host } = mountApp('/dashboard')
    await settle(router)
    expect(host.querySelector('[data-testid="side-menu"]')?.textContent).toContain('部门管理')
  })

  it('v-permission hides write controls the user may not use', async () => {
    backend({ me: me(['system:dept:list']), depts: [dept] })
    const { router, host } = mountApp('/system/depts')
    await settle(router)
    expect(host.querySelector<HTMLElement>('[data-testid="dept-create"]')!.style.display).toBe('none') // 没有 system:dept:create
    expect(host.querySelector<HTMLElement>('[data-testid="dept-add-child"]')!.style.display).toBe('none')
  })

  it('v-permission shows write controls when the permission is granted', async () => {
    backend({ me: me(['system:dept:list', 'system:dept:create']), depts: [dept] })
    const { router, host } = mountApp('/system/depts')
    await settle(router)
    expect(host.querySelector<HTMLElement>('[data-testid="dept-create"]')!.style.display).toBe('')
    expect(host.querySelector<HTMLElement>('[data-testid="dept-add-child"]')!.style.display).toBe('')
  })

  it('redirects / to the dashboard and renders unknown paths as 404', async () => {
    backend({ me: me([]) })
    const { router, host } = mountApp('/')
    await settle(router)
    expect(router.currentRoute.value.path).toBe('/dashboard')

    await router.push('/no/such/page')
    await settle(router)
    expect(host.textContent).toContain('页面不存在')
  })
})

describe('personal profile', () => {
  it('edits the current user profile from the user menu and skips untouched masked contacts', async () => {
    const state: State = { me: me([]) }
    const api = backend(state)
    const { router, host } = mountApp('/dashboard')
    await settle(router)

    host.querySelector<HTMLButtonElement>('[data-testid="user-area"]')!.click()
    await settle(router)
    host.querySelector<HTMLButtonElement>('[data-testid="profile-open"]')!.click()
    await settle(router)

    const modal = document.body.querySelector<HTMLElement>('.ant-modal')!
    expect(modal.textContent).toContain('个人资料')
    const avatarBox = modal.querySelector<HTMLElement>('[data-testid="profile-avatar"]')!
    expect(avatarBox.textContent).toContain('更换头像')
    const nickname = modal.querySelector<HTMLInputElement>('[data-testid="profile-nickname"]')!
    expect(nickname.value).toBe('管理员')
    // 联系方式脱敏回显:不编辑就不该进入请求体
    expect(modal.querySelector<HTMLInputElement>('[data-testid="profile-email"]')!.value).toBe('b***@example.com')
    expect(modal.querySelector<HTMLInputElement>('[data-testid="profile-mobile"]')!.value).toBe('138****8000')

    nickname.value = '平台管理员'
    nickname.dispatchEvent(new Event('input', { bubbles: true }))
    modal.querySelector<HTMLElement>('.ant-btn-primary')!.click()
    await settle(router)

    expect(api.called('PUT', '/api/v1/auth/profile')[0]?.body).toEqual({ nickname: '平台管理员' })
    expect(host.querySelector('[data-testid="user-name"]')?.textContent).toContain('平台管理员')
  })
})
