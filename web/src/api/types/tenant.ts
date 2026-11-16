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
