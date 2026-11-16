import type { RoleBrief } from './role'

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

/** 联系方式明文,只有「查看敏感信息」接口返回(需要 data:unmask,并写审计)。 */
export interface UserSensitiveResp {
  id: string
  email: string | null
  mobile: string | null
}
