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
