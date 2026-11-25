/**
 * 与后端 /api/v1 对接的最小客户端。
 *
 * 约定(对应架构文档第 13 节):
 * - 响应统一为 { code, message, data, traceId },code=0 表示成功;
 * - Long 型 ID 一律是字符串,前端不得当作 number 处理;
 * - 会话使用 httpOnly Cookie(浏览器自动携带,JS 不可读),写操作需带 X-XSRF-TOKEN(取自 XSRF-TOKEN Cookie)。
 */

import type {
  SecurityCheckReport,
  UserSensitiveResp,
  AuditLogQuery,
  AuditLogResp,
  LoginLogQuery,
  LoginLogResp,
  MeResp,
  LoginReq,
  TenantOption,
  ChangePasswordReq,
  DeptResp,
  DeptCreateReq,
  DeptUpdateReq,
  PageResult,
  RoleBrief,
  UserResp,
  UserQuery,
  UserCreateReq,
  UserUpdateReq,
  ResetPasswordResp,
  RoleResp,
  RoleDetailResp,
  RoleQuery,
  RoleCreateReq,
  RoleUpdateReq,
  MenuNodeResp,
  ConfigResp,
  ConfigQuery,
  ConfigCreateReq,
  ConfigUpdateReq,
  JobResp,
  JobQuery,
  JobCreateReq,
  JobUpdateReq,
  JobMeta,
  JobLogResp,
  JobLogQuery,
  DictTypeResp,
  DictDataResp,
  DictOptionResp,
  PackageResp,
  PackageDetailResp,
  PackageBrief,
  PackageCreateReq,
  PackageUpdateReq,
  TenantResp,
  TenantQuery,
  TenantCreateReq,
  TenantAdminResetReq,
  TenantAdminResp,
  TenantCreateResp,
  TenantUpdateReq,
  MenuResp,
  MenuCreateReq,
  MenuUpdateReq,
  FileResp,
  FileQuery,
  FileUpdateReq,
  ProfileResp,
  ProfileUpdateReq,
  GadgetResp,
  GadgetQuery,
  GadgetCreateReq,
  GadgetUpdateReq,
  WorkflowDefinition,
  WorkflowDefinitionDetail,
  WorkflowDefinitionCreateReq,
  WorkflowDefinitionSaveReq,
  WorkflowDefinitionQuery,
  WorkflowInstance,
  WorkflowInstanceDetail,
  WorkflowInstanceQuery,
  WorkflowStartReq,
  WorkflowTask,
  WorkflowTaskQuery,
  WorkflowCompleteReq,
  WorkflowLeave,
  WorkflowLeaveCreateReq,
  WorkflowLeaveQuery,
} from './types'

export interface ApiResult<T> {
  code: number
  message: string
  data: T
  traceId?: string
}

/** 与后端 CommonErrorCode 保持一致。 */
export const ErrorCodes = {
  BAD_REQUEST: 1000,
  NOT_FOUND: 1001,
  CONFLICT: 1002,
  PAYLOAD_TOO_LARGE: 1003,
  UNSUPPORTED_MEDIA_TYPE: 1004,
  UNAUTHORIZED: 2000,
  FORBIDDEN: 2001,
  LOGIN_FAILED: 2002,
  TOO_MANY_REQUESTS: 2003,
  PASSWORD_CHANGE_REQUIRED: 2005,
  CSRF_INVALID: 2006,
  WEAK_PASSWORD: 2007,
  /** 请求打到已被卸载的插件(HTTP 404)。页面应展示"模块已关闭",而不是普通报错。 */
  MODULE_CLOSED: 4404,
} as const

export class ApiError extends Error {
  constructor(
    public readonly code: number,
    message: string,
    public readonly status: number,
    public readonly traceId?: string,
  ) {
    super(message)
    this.name = 'ApiError'
  }
}

export interface ApiClientOptions {
  baseUrl?: string
  fetchImpl?: typeof fetch
  /** 读取 Cookie,默认取 document.cookie;测试时可注入。 */
  cookieReader?: () => string
  /** 会话失效(401 且错误码为 2000)时回调。登录失败(2002)不会触发。 */
  onUnauthorized?: () => void
  /**
   * 服务端因权限版本变化重载了当前会话的权限(响应头 X-Permission-Refreshed: true)时回调,
   * 调用方应重新拉取 /auth/me 以刷新菜单与按钮。成功与失败的响应都会触发(权限被收回时恰好是 403)。
   */
  onPermissionRefreshed?: () => void
}

export type HttpMethod = 'GET' | 'POST' | 'PUT' | 'DELETE'

const SYSTEM = '/api/v1/system'
const USERS = `${SYSTEM}/users`
const ROLES = `${SYSTEM}/roles`
const CONFIGS = `${SYSTEM}/configs`
const TENANTS = `${SYSTEM}/tenants`
const PACKAGES = `${SYSTEM}/tenant-packages`
const MENUS = `${SYSTEM}/menus`
const JOBS = `${SYSTEM}/jobs`
const FILES = `${SYSTEM}/files`
const AUDIT = '/api/v1/audit'
/**
 * 业务插件的接口前缀:约定为 /api/v1/plugin/{pluginId}/**。
 * 这个约定有实际用途——插件被卸载后,后端能凭它认出"这条请求属于某个已关掉的模块",
 * 返回「请求的模块已关闭」而不是一句通用的 404(见 PluginNotFoundExplainer)。
 */
const PLUGIN = '/api/v1/plugin/demo'
const GADGETS = `${PLUGIN}/gadgets`

/**
 * 工作流插件的接口前缀。约定依然是 /api/v1/plugin/{pluginId}/**，
 * 卸载插件后前端能收到「模块已关闭」而不是一个普通 404。
 */
const WORKFLOW = '/api/v1/plugin/workflow'
const WF_DEFINITIONS = `${WORKFLOW}/definitions`
const WF_INSTANCES = `${WORKFLOW}/instances`
const WF_TASKS = `${WORKFLOW}/tasks`
const WF_LEAVES = `${WORKFLOW}/leaves`

/** 查询串:忽略 undefined / null / 空字符串。 */
export function toQuery(params: object): string {
  const search = new URLSearchParams()
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && value !== '') search.set(key, String(value))
  }
  const text = search.toString()
  return text ? `?${text}` : ''
}

function readCookie(name: string, cookies: string): string | undefined {
  for (const part of cookies.split(';')) {
    const [key, ...rest] = part.trim().split('=')
    if (key === name) return decodeURIComponent(rest.join('='))
  }
  return undefined
}

export function createApiClient(options: ApiClientOptions = {}) {
  // 同源反代时 VITE_API_BASE 留空,请求就是 /api/v1/...;
  // 需要换源或挂子路径时在构建前设置,见 src/env.d.ts 与 docs/04-部署与运维.md。
  const configured = import.meta.env?.VITE_API_BASE?.trim()
  const baseUrl = options.baseUrl ?? (configured ? configured.replace(/\/+$/, '') : '')
  const doFetch = options.fetchImpl ?? ((...args: Parameters<typeof fetch>) => fetch(...args))
  const cookies = options.cookieReader ?? (() => (typeof document === 'undefined' ? '' : document.cookie))

  /** 统一解包:权限刷新通知、业务错误码、traceId 都在这里处理。 */
  async function unwrap<T>(response: Response): Promise<T> {
    if (response.headers.get('X-Permission-Refreshed') === 'true') {
      options.onPermissionRefreshed?.()
    }

    let payload: ApiResult<T> | undefined
    try {
      payload = (await response.json()) as ApiResult<T>
    } catch {
      throw new ApiError(-1, `服务器返回了无法解析的响应 (HTTP ${response.status})`, response.status)
    }
    if (!response.ok || payload.code !== 0) {
      if (response.status === 401 && payload.code === ErrorCodes.UNAUTHORIZED) {
        options.onUnauthorized?.()
      }
      throw new ApiError(payload.code, payload.message, response.status, payload.traceId)
    }
    return payload.data
  }

  function withCsrf(headers: Record<string, string>): Record<string, string> {
    const token = readCookie('XSRF-TOKEN', cookies())
    if (token) headers['X-XSRF-TOKEN'] = token
    return headers
  }

  async function request<T>(method: HttpMethod, path: string, body?: unknown): Promise<T> {
    const headers: Record<string, string> = { Accept: 'application/json' }
    if (body !== undefined) headers['Content-Type'] = 'application/json'
    if (method !== 'GET') withCsrf(headers)

    const response = await doFetch(`${baseUrl}${path}`, {
      method,
      headers,
      credentials: 'include',
      body: body === undefined ? undefined : JSON.stringify(body),
    })
    return unwrap<T>(response)
  }

  /**
   * multipart 上传:不要手动设置 Content-Type,否则浏览器无法带上 boundary。
   * CSRF 头、Cookie 与错误码处理与 JSON 请求一致。
   */
  async function requestForm<T>(path: string, form: FormData): Promise<T> {
    const response = await doFetch(`${baseUrl}${path}`, {
      method: 'POST',
      headers: withCsrf({ Accept: 'application/json' }),
      credentials: 'include',
      body: form,
    })
    return unwrap<T>(response)
  }

  /** 登录前确保已有 CSRF Cookie(后端对登录接口同样校验 CSRF)。 */
  async function ensureCsrf(): Promise<void> {
    if (!readCookie('XSRF-TOKEN', cookies())) {
      await request<null>('GET', '/api/v1/auth/csrf')
    }
  }

  return {
    request,
    auth: {
      async login(req: LoginReq): Promise<MeResp> {
        await ensureCsrf()
        return request<MeResp>('POST', '/api/v1/auth/login', req)
      },
      /** 登录页的租户下拉(未登录可访问,只含编码与名称)。 */
      tenants: () => request<TenantOption[]>('GET', '/api/v1/auth/tenants'),
      logout: () => request<null>('POST', '/api/v1/auth/logout'),
      me: () => request<MeResp>('GET', '/api/v1/auth/me'),
      /** 个人资料:只含自己的信息,邮箱与手机号脱敏。 */
      profile: () => request<ProfileResp>('GET', '/api/v1/auth/profile'),
      updateProfile: (req: ProfileUpdateReq) => request<ProfileResp>('PUT', '/api/v1/auth/profile', req),
      /** 头像地址:带 v=<文件ID> 作为版本,换头像后能绕过浏览器缓存。 */
      avatarUrl: (version?: string | null) =>
        `${baseUrl}/api/v1/auth/avatar${version ? `?v=${encodeURIComponent(version)}` : ''}`,
      uploadAvatar: (file: File) => {
        const form = new FormData()
        form.append('file', file)
        return requestForm<ProfileResp>('/api/v1/auth/avatar', form)
      },
      removeAvatar: () => request<ProfileResp>('DELETE', '/api/v1/auth/avatar'),
      changePassword: (req: ChangePasswordReq) => request<null>('POST', '/api/v1/auth/password', req),
    },
    depts: {
      list: () => request<DeptResp[]>('GET', '/api/v1/system/depts'),
      get: (id: string) => request<DeptResp>('GET', `/api/v1/system/depts/${id}`),
      create: (req: DeptCreateReq) => request<DeptResp>('POST', '/api/v1/system/depts', req),
      update: (id: string, req: DeptUpdateReq) =>
        request<DeptResp>('PUT', `/api/v1/system/depts/${id}`, req),
      remove: (id: string) => request<null>('DELETE', `/api/v1/system/depts/${id}`),
    },
    users: {
      page: (query: UserQuery = {}) => request<PageResult<UserResp>>('GET', `${USERS}${toQuery(query)}`),
      get: (id: string) => request<UserResp>('GET', `${USERS}/${id}`),
      /** 联系方式明文:需要 data:unmask,每次调用都会被审计。 */
      sensitive: (id: string) => request<UserSensitiveResp>('GET', `${USERS}/${id}/sensitive`),
      create: (req: UserCreateReq) => request<UserResp>('POST', USERS, req),
      update: (id: string, req: UserUpdateReq) => request<UserResp>('PUT', `${USERS}/${id}`, req),
      remove: (id: string) => request<null>('DELETE', `${USERS}/${id}`),
      setStatus: (id: string, status: number) => request<UserResp>('PUT', `${USERS}/${id}/status`, { status }),
      resetPassword: (id: string, newPassword?: string) =>
        request<ResetPasswordResp>('POST', `${USERS}/${id}/reset-password`, newPassword ? { newPassword } : {}),
      unlock: (id: string) => request<null>('POST', `${USERS}/${id}/unlock`),
      assignRoles: (id: string, roleIds: string[]) => request<UserResp>('PUT', `${USERS}/${id}/roles`, { roleIds }),
      forceLogout: (id: string) => request<{ kickedSessions: number }>('POST', `${USERS}/${id}/force-logout`),
    },
    roles: {
      page: (query: RoleQuery = {}) => request<PageResult<RoleResp>>('GET', `${ROLES}${toQuery(query)}`),
      options: () => request<RoleBrief[]>('GET', `${ROLES}/options`),
      assignableMenus: () => request<MenuNodeResp[]>('GET', `${ROLES}/assignable-menus`),
      get: (id: string) => request<RoleDetailResp>('GET', `${ROLES}/${id}`),
      create: (req: RoleCreateReq) => request<RoleResp>('POST', ROLES, req),
      update: (id: string, req: RoleUpdateReq) => request<RoleResp>('PUT', `${ROLES}/${id}`, req),
      remove: (id: string) => request<null>('DELETE', `${ROLES}/${id}`),
      assignMenus: (id: string, menuIds: string[]) =>
        request<RoleDetailResp>('PUT', `${ROLES}/${id}/menus`, { menuIds }),
      assignDataScope: (id: string, dataScope: number, deptIds: string[] = []) =>
        request<RoleDetailResp>('PUT', `${ROLES}/${id}/data-scope`, { dataScope, deptIds }),
    },
    tenants: {
      page: (query: TenantQuery = {}) => request<PageResult<TenantResp>>('GET', `${TENANTS}${toQuery(query)}`),
      get: (id: string) => request<TenantResp>('GET', `${TENANTS}/${id}`),
      create: (req: TenantCreateReq) => request<TenantCreateResp>('POST', TENANTS, req),
      update: (id: string, req: TenantUpdateReq) => request<TenantResp>('PUT', `${TENANTS}/${id}`, req),
      setStatus: (id: string, status: number) => request<TenantResp>('PUT', `${TENANTS}/${id}/status`, { status }),
      remove: (id: string) => request<null>('DELETE', `${TENANTS}/${id}`),
      admins: (id: string) => request<TenantAdminResp[]>('GET', `${TENANTS}/${id}/admins`),
      resetAdminPassword: (id: string, req: TenantAdminResetReq) =>
        request<ResetPasswordResp>('POST', `${TENANTS}/${id}/reset-admin-password`, req),
    },
    packages: {
      page: (query: { keyword?: string; status?: number; page?: number; size?: number } = {}) =>
        request<PageResult<PackageResp>>('GET', `${PACKAGES}${toQuery(query)}`),
      options: () => request<PackageBrief[]>('GET', `${PACKAGES}/options`),
      menuOptions: () => request<MenuNodeResp[]>('GET', `${PACKAGES}/menu-options`),
      get: (id: string) => request<PackageDetailResp>('GET', `${PACKAGES}/${id}`),
      create: (req: PackageCreateReq) => request<PackageDetailResp>('POST', PACKAGES, req),
      update: (id: string, req: PackageUpdateReq) => request<PackageDetailResp>('PUT', `${PACKAGES}/${id}`, req),
      remove: (id: string) => request<null>('DELETE', `${PACKAGES}/${id}`),
    },
    menus: {
      list: () => request<MenuResp[]>('GET', MENUS),
      create: (req: MenuCreateReq) => request<MenuResp>('POST', MENUS, req),
      update: (id: string, req: MenuUpdateReq) => request<MenuResp>('PUT', `${MENUS}/${id}`, req),
      remove: (id: string) => request<null>('DELETE', `${MENUS}/${id}`),
    },
    jobs: {
      page: (query: JobQuery = {}) => request<PageResult<JobResp>>('GET', `${JOBS}${toQuery(query)}`),
      meta: () => request<JobMeta>('GET', `${JOBS}/meta`),
      create: (req: JobCreateReq) => request<JobResp>('POST', JOBS, req),
      update: (id: string, req: JobUpdateReq) => request<JobResp>('PUT', `${JOBS}/${id}`, req),
      setStatus: (id: string, status: number) => request<JobResp>('PUT', `${JOBS}/${id}/status`, { status }),
      remove: (id: string) => request<null>('DELETE', `${JOBS}/${id}`),
      /** 立即异步执行一次;结果在执行日志里看。 */
      run: (id: string) => request<null>('POST', `${JOBS}/${id}/run`),
      logs: (query: JobLogQuery = {}) => request<PageResult<JobLogResp>>('GET', `${JOBS}/logs${toQuery(query)}`),
    },
    files: {
      page: (query: FileQuery = {}) => request<PageResult<FileResp>>('GET', `${FILES}${toQuery(query)}`),
      get: (id: string) => request<FileResp>('GET', `${FILES}/${id}`),
      /** 上传单个文件;bizType / bizId 用于把附件挂到业务对象上。 */
      upload: (file: File, meta: { bizType?: string; bizId?: string; remark?: string } = {}) => {
        const form = new FormData()
        form.append('file', file)
        if (meta.bizType) form.append('bizType', meta.bizType)
        if (meta.bizId) form.append('bizId', meta.bizId)
        if (meta.remark) form.append('remark', meta.remark)
        return requestForm<FileResp>(FILES, form)
      },
      update: (id: string, req: FileUpdateReq) => request<FileResp>('PUT', `${FILES}/${id}`, req),
      remove: (id: string) => request<null>('DELETE', `${FILES}/${id}`),
      /** 下载 / 预览地址:带 Cookie 的同源 GET,inline=true 仅对图片与 PDF 生效。 */
      contentUrl: (id: string, inline = false) =>
        `${baseUrl}${FILES}/${id}/content${inline ? '?inline=true' : ''}`,
    },
    security: {
      check: () => request<SecurityCheckReport>('GET', `${SYSTEM}/security-check`),
    },
    audit: {
      operateLogs: (query: AuditLogQuery = {}) =>
        request<PageResult<AuditLogResp>>('GET', `${AUDIT}/operate-logs${toQuery(query)}`),
      operateLog: (id: string) => request<AuditLogResp>('GET', `${AUDIT}/operate-logs/${id}`),
      /** 某个业务对象的变更历史(只含成功且有字段变更的记录,最新在前)。 */
      history: (bizType: string, bizId: string, page = 1, size = 20) =>
        request<PageResult<AuditLogResp>>('GET', `${AUDIT}/history${toQuery({ bizType, bizId, page, size })}`),
      loginLogs: (query: LoginLogQuery = {}) =>
        request<PageResult<LoginLogResp>>('GET', `${AUDIT}/login-logs${toQuery(query)}`),
    },
    configs: {
      page: (query: ConfigQuery = {}) => request<PageResult<ConfigResp>>('GET', `${CONFIGS}${toQuery(query)}`),
      create: (req: ConfigCreateReq) => request<ConfigResp>('POST', CONFIGS, req),
      update: (id: string, req: ConfigUpdateReq) => request<ConfigResp>('PUT', `${CONFIGS}/${id}`, req),
      remove: (id: string) => request<null>('DELETE', `${CONFIGS}/${id}`),
    },
    dicts: {
      pageTypes: (query: { keyword?: string; page?: number; size?: number } = {}) =>
        request<PageResult<DictTypeResp>>('GET', `${SYSTEM}/dict-types${toQuery(query)}`),
      createType: (req: { type: string; name: string; remark?: string }) =>
        request<DictTypeResp>('POST', `${SYSTEM}/dict-types`, req),
      updateType: (id: string, req: { name?: string; status?: number; remark?: string }) =>
        request<DictTypeResp>('PUT', `${SYSTEM}/dict-types/${id}`, req),
      removeType: (id: string) => request<null>('DELETE', `${SYSTEM}/dict-types/${id}`),
      listData: (dictType: string) =>
        request<DictDataResp[]>('GET', `${SYSTEM}/dict-data${toQuery({ dictType })}`),
      options: (dictType: string) =>
        request<DictOptionResp[]>('GET', `${SYSTEM}/dict-data/options${toQuery({ dictType })}`),
      createData: (req: { dictType: string; label: string; value: string; sort?: number; color?: string; remark?: string }) =>
        request<DictDataResp>('POST', `${SYSTEM}/dict-data`, req),
      updateData: (id: string, req: { label?: string; sort?: number; color?: string; status?: number; remark?: string }) =>
        request<DictDataResp>('PUT', `${SYSTEM}/dict-data/${id}`, req),
      removeData: (id: string) => request<null>('DELETE', `${SYSTEM}/dict-data/${id}`),
    },
    /** 示例插件(shi-plugin-demo)。接口由插件 jar 提供,核心前端只是借住一个页面。 */
    gadgets: {
      page: (query: GadgetQuery = {}) => request<PageResult<GadgetResp>>('GET', `${GADGETS}${toQuery(query)}`),
      detail: (id: string) => request<GadgetResp>('GET', `${GADGETS}/${id}`),
      create: (req: GadgetCreateReq) => request<GadgetResp>('POST', GADGETS, req),
      update: (id: string, req: GadgetUpdateReq) => request<GadgetResp>('PUT', `${GADGETS}/${id}`, req),
      remove: (id: string) => request<null>('DELETE', `${GADGETS}/${id}`),
    },
    /** 工作流插件(shi-plugin-workflow)。 */
    workflow: {
      definitions: {
        page: (query: WorkflowDefinitionQuery = {}) =>
          request<PageResult<WorkflowDefinition>>('GET', `${WF_DEFINITIONS}${toQuery(query)}`),
        options: () => request<WorkflowDefinition[]>('GET', `${WF_DEFINITIONS}/options`),
        get: (id: string) => request<WorkflowDefinitionDetail>('GET', `${WF_DEFINITIONS}/${id}`),
        create: (req: WorkflowDefinitionCreateReq) =>
          request<WorkflowDefinition>('POST', WF_DEFINITIONS, req),
        save: (id: string, req: WorkflowDefinitionSaveReq) =>
          request<WorkflowDefinition>('PUT', `${WF_DEFINITIONS}/${id}`, req),
        publish: (id: string) => request<WorkflowDefinition>('POST', `${WF_DEFINITIONS}/${id}/publish`),
        remove: (id: string) => request<null>('DELETE', `${WF_DEFINITIONS}/${id}`),
      },
      instances: {
        page: (query: WorkflowInstanceQuery = {}) =>
          request<PageResult<WorkflowInstance>>('GET', `${WF_INSTANCES}${toQuery(query)}`),
        get: (id: string) => request<WorkflowInstanceDetail>('GET', `${WF_INSTANCES}/${id}`),
        byBiz: (bizType: string, bizId: string) =>
          request<WorkflowInstanceDetail>('GET', `${WF_INSTANCES}/by-biz${toQuery({ bizType, bizId })}`),
        start: (req: WorkflowStartReq) => request<WorkflowInstance>('POST', WF_INSTANCES, req),
        withdraw: (id: string, reason?: string) =>
          request<null>('POST', `${WF_INSTANCES}/${id}/withdraw`, { reason }),
      },
      tasks: {
        page: (query: WorkflowTaskQuery = {}) =>
          request<PageResult<WorkflowTask>>('GET', `${WF_TASKS}${toQuery(query)}`),
        complete: (id: string, req: WorkflowCompleteReq) =>
          request<null>('POST', `${WF_TASKS}/${id}/complete`, req),
      },
      leaves: {
        page: (query: WorkflowLeaveQuery = {}) =>
          request<PageResult<WorkflowLeave>>('GET', `${WF_LEAVES}${toQuery(query)}`),
        create: (req: WorkflowLeaveCreateReq) => request<WorkflowLeave>('POST', WF_LEAVES, req),
        withdraw: (id: string, reason?: string) =>
          request<null>('POST', `${WF_LEAVES}/${id}/withdraw${toQuery({ reason })}`),
      },
    },
  }
}

export type ApiClient = ReturnType<typeof createApiClient>
