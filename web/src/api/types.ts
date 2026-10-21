/**
 * 与后端 /api/v1 对应的请求/响应类型。Long 型 ID 一律是字符串,前端不得当作 number 处理。
 */

export interface MeResp {
  userId: string
  username: string
  nickname: string
  tenantId: string
  tenantCode: string | null
  tenantName: string | null
  deptId: string | null
  mustChangePassword: boolean
  /** 仅用于菜单/按钮显隐;服务端始终重新校验。 */
  permissions: string[]
  /** 用户可达的导航树(目录 + 菜单,不含按钮):侧栏与路由的唯一来源。 */
  menus: NavMenu[]
}

/** 导航树节点。type:1 目录 2 菜单;visible 为 false 的菜单有路由但不进侧栏。 */
export interface NavMenu {
  id: string
  parentId: string
  name: string
  type: number
  permission: string | null
  path: string | null
  component: string | null
  icon: string | null
  visible: boolean
  keepAlive: boolean
  children: NavMenu[]
}

export interface LoginReq {
  tenantCode: string
  username: string
  password: string
}

/** 登录页租户下拉项:只有编码和名称,未登录即可获取。 */
export interface TenantOption {
  code: string
  name: string
}

export interface ChangePasswordReq {
  oldPassword: string
  newPassword: string
}

export interface DeptResp {
  id: string
  parentId: string
  name: string
  sort: number
  leaderId: string | null
  status: number
  createdAt: string
}

export interface DeptCreateReq {
  parentId: string
  name: string
  sort?: number
  leaderId?: string
}

export interface DeptUpdateReq {
  name?: string
  sort?: number
  leaderId?: string
  status?: number
}

/** 分页响应,page 从 1 开始。 */
export interface PageResult<T> {
  records: T[]
  total: number
  page: number
  size: number
}

export interface RoleBrief {
  id: string
  code: string
  name: string
  status: number
}

export interface UserResp {
  id: string
  deptId: string | null
  username: string
  nickname: string
  /** 脱敏值(如 a***@x.com):不要原样提交回去。明文见 users.sensitive。 */
  email: string | null
  /** 脱敏值(如 138****5678)。 */
  mobile: string | null
  avatar: string | null
  status: number
  mustChangePassword: boolean
  lockedUntil: string | null
  lastLoginAt: string | null
  lastLoginIp: string | null
  remark: string | null
  createdAt: string
  roles: RoleBrief[]
}

export interface UserQuery {
  keyword?: string
  deptId?: string
  status?: number
  page?: number
  size?: number
}

export interface UserCreateReq {
  username: string
  password: string
  nickname: string
  deptId: string
  email?: string
  mobile?: string
  remark?: string
  roleIds?: string[]
}

/** 未出现的字段保持不变;email / mobile / remark 传空字符串表示清空。 */
export interface UserUpdateReq {
  nickname?: string
  deptId?: string
  email?: string
  mobile?: string
  remark?: string
}

/** generatedPassword 仅在系统生成了随机密码时有值,只返回这一次。 */
export interface ResetPasswordResp {
  generatedPassword?: string
}

export interface RoleResp {
  id: string
  code: string
  name: string
  /** 1 内置 2 自定义 */
  type: number
  /** 1 全部 2 本部门及以下 3 仅本部门 4 仅本人 5 自定义 */
  dataScope: number
  sort: number
  status: number
  remark: string | null
  createdAt: string
}

export interface RoleDetailResp {
  role: RoleResp
  menuIds: string[]
  deptIds: string[]
}

export interface RoleQuery {
  keyword?: string
  status?: number
  page?: number
  size?: number
}

export interface RoleCreateReq {
  code: string
  name: string
  sort?: number
  remark?: string
}

export interface RoleUpdateReq {
  name?: string
  sort?: number
  status?: number
  remark?: string
}

/** 可授权的菜单/权限点(平铺,按 parentId 组树)。type:1 目录 2 菜单 3 按钮。 */
export interface MenuNodeResp {
  id: string
  parentId: string
  name: string
  type: number
  permission: string | null
  sort: number
}

export interface ConfigResp {
  id: string
  configKey: string
  /** 敏感参数始终是占位符 ******。 */
  configValue: string
  name: string
  sensitive: number
  remark: string | null
  createdAt: string
  updatedAt: string
}

export interface ConfigQuery {
  keyword?: string
  page?: number
  size?: number
}

export interface ConfigCreateReq {
  configKey: string
  configValue: string
  name: string
  sensitive?: number
  remark?: string
}

export interface ConfigUpdateReq {
  name?: string
  configValue?: string
  sensitive?: number
  remark?: string
}

/** 定时任务(平台专属)。时间均为 UTC。 */
export interface JobResp {
  id: string
  name: string
  handler: string
  params: string | null
  /** 6 位 cron(秒 分 时 日 月 周),按 JobMeta.timezone 解释。 */
  cronExpression: string
  /** 0 启用,1 停用。 */
  status: number
  lockAtMostSeconds: number
  /** 1 内置:不可删除、不可换处理器。 */
  builtin: number
  remark: string | null
  lastRunAt: string | null
  /** 最近一次结果:1 成功,2 失败。 */
  lastStatus: number | null
  lastDurationMs: number | null
  /** 仅启用的任务有值。 */
  nextRunAt: string | null
  createdAt: string
  updatedAt: string
}

export interface JobQuery {
  keyword?: string
  status?: number
  page?: number
  size?: number
}

export interface JobCreateReq {
  name: string
  handler: string
  params?: string
  cronExpression: string
  lockAtMostSeconds?: number
  remark?: string
}

/** 字段缺省表示不修改;params 传空串表示清空。 */
export interface JobUpdateReq {
  name?: string
  params?: string
  cronExpression?: string
  lockAtMostSeconds?: number
  remark?: string
}

export interface JobMeta {
  timezone: string
  handlers: { name: string; description: string }[]
}

export interface JobLogResp {
  id: string
  jobId: string
  jobName: string
  handler: string
  /** 1 定时,2 手动。 */
  triggerType: number
  /** 0 运行中,1 成功,2 失败。 */
  status: number
  startedAt: string
  finishedAt: string | null
  durationMs: number | null
  message: string | null
  node: string | null
  triggeredBy: string | null
}

export interface JobLogQuery {
  jobId?: string
  status?: number
  page?: number
  size?: number
}

export interface DictTypeResp {
  id: string
  type: string
  name: string
  status: number
  remark: string | null
  createdAt: string
}

export interface DictDataResp {
  id: string
  dictType: string
  label: string
  value: string
  sort: number
  color: string | null
  status: number
  remark: string | null
}

export interface DictOptionResp {
  label: string
  value: string
  color: string | null
}

// ------------------------------------------------------------------ 审计

export type DataLevel = 'PUBLIC' | 'INTERNAL' | 'CONFIDENTIAL' | 'RESTRICTED'

/** 一个字段的变更。RESTRICTED 字段没有 old / new(只表示"已变更");CONFIDENTIAL 字段是脱敏值。 */
export interface FieldChange {
  field: string
  label: string
  old?: string | number | boolean | null
  new?: string | number | boolean | null
  level: DataLevel
}

/** 时间为不带时区的 UTC。resultCode 为 0 表示成功。 */
export interface AuditLogResp {
  id: string
  actorType: number
  userId: string | null
  username: string | null
  onBehalfOf: string | null
  module: string
  action: string
  /** 1 新增 2 修改 3 删除 4 其他。 */
  opType: number
  bizType: string | null
  bizId: string | null
  httpMethod: string | null
  requestUri: string | null
  requestParams: Record<string, unknown> | null
  changes: FieldChange[]
  clientIp: string | null
  userAgent: string | null
  traceId: string | null
  resultCode: number
  errorMessage: string | null
  durationMs: number | null
  createdAt: string
}

/** from / to 是 ISO-8601 时刻(如 2026-10-19T00:00:00.000Z),区间 [from, to)。 */
export interface AuditLogQuery {
  username?: string
  module?: string
  action?: string
  opType?: number
  bizType?: string
  bizId?: string
  success?: boolean
  from?: string
  to?: string
  page?: number
  size?: number
}

export interface LoginLogResp {
  id: string
  userId: string | null
  username: string
  success: boolean
  failReason: string | null
  clientIp: string | null
  userAgent: string | null
  traceId: string | null
  createdAt: string
}

export interface LoginLogQuery {
  username?: string
  clientIp?: string
  success?: boolean
  from?: string
  to?: string
  page?: number
  size?: number
}

/** 联系方式明文,只有「查看敏感信息」接口返回(需要 data:unmask,并写审计)。 */
export interface UserSensitiveResp {
  id: string
  email: string | null
  mobile: string | null
}

// ------------------------------------------------------------------ 安全体检

export type CheckStatus = 'PASS' | 'WARN' | 'FAIL'
export type CheckSeverity = 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL'

export interface SecurityCheckItem {
  id: string
  title: string
  severity: CheckSeverity
  status: CheckStatus
  message: string
  advice: string | null
}

/** items 已按"失败 → 警告 → 通过、严重度降序"排好。production 为 false 时部分检查项不作要求。 */
export interface SecurityCheckReport {
  ranAt: string
  durationMs: number
  production: boolean
  summary: { total: number; passed: number; warned: number; failed: number }
  items: SecurityCheckItem[]
}

// ---------------------------------------------------------------- 租户 / 套餐 / 菜单(平台管理员)

export interface PackageResp {
  id: string
  name: string
  /** 0 启用 1 停用 */
  status: number
  remark: string | null
  /** 平台内置套餐:包含全部菜单,自动维护,只能改名称和备注 */
  builtin: boolean
  tenantCount: number
  createdAt: string
}

export interface PackageDetailResp {
  pkg: PackageResp
  menuIds: string[]
}

export interface PackageBrief {
  id: string
  name: string
}

export interface PackageCreateReq {
  name: string
  remark?: string
  menuIds: string[]
}

/** 未出现的字段保持不变;menuIds 给出时整体替换并立即同步到所有使用该套餐的租户。 */
export interface PackageUpdateReq {
  name?: string
  status?: number
  remark?: string
  menuIds?: string[]
}

export interface TenantResp {
  id: string
  code: string
  name: string
  packageId: string
  packageName: string | null
  /** 脱敏值:原样提交表示不修改。 */
  contactName: string | null
  /** 脱敏值(如 138****5678):原样提交表示不修改。 */
  contactPhone: string | null
  domain: string | null
  /** -1 不限 */
  maxUsers: number
  /** UTC,空表示永久有效 */
  expireAt: string | null
  status: number
  remark: string | null
  platform: boolean
  createdAt: string
}

export interface TenantQuery {
  keyword?: string
  status?: number
  packageId?: string
  page?: number
  size?: number
}

export interface TenantCreateReq {
  code: string
  name: string
  packageId: string
  contactName?: string
  contactPhone?: string
  domain?: string
  maxUsers?: number
  expireAt?: string
  remark?: string
  adminUsername: string
  adminNickname?: string
  adminPassword?: string
}

/** initialPassword 仅在系统生成了随机密码时有值,只返回这一次。 */
export interface TenantCreateResp {
  tenant: TenantResp
  adminUsername: string
  initialPassword?: string
}

/** 租户的内置管理员。status:0 启用 1 停用。 */
export interface TenantAdminResp {
  userId: string
  username: string
  nickname: string
  status: number
}

/** 重置租户管理员密码:reason 必填并写入审计;userId 在租户有多个管理员时指定;newPassword 为空则系统生成。 */
export interface TenantAdminResetReq {
  userId?: string
  reason: string
  newPassword?: string
}

/** 整体提交;expireAt 为空表示永久有效。 */
export interface TenantUpdateReq {
  name: string
  packageId: string
  contactName?: string
  contactPhone?: string
  domain?: string
  maxUsers: number
  expireAt?: string | null
  status: number
  remark?: string
}

export interface MenuResp {
  id: string
  parentId: string
  name: string
  /** 1 目录 2 菜单 3 按钮 */
  type: number
  permission: string | null
  path: string | null
  component: string | null
  icon: string | null
  sort: number
  visible: number
  keepAlive: number
  /** 0 启用 1 停用 */
  status: number
  /** 迁移脚本内置的菜单:不可删除 */
  seed: boolean
  createdAt: string
}

export interface MenuCreateReq {
  parentId: string
  name: string
  type: number
  permission?: string
  path?: string
  component?: string
  icon?: string
  sort?: number
  visible?: number
  keepAlive?: number
}

/** 权限标识、类型、上级创建后不可修改。 */
export interface MenuUpdateReq {
  name?: string
  path?: string
  component?: string
  icon?: string
  sort?: number
  visible?: number
  keepAlive?: number
  status?: number
}
