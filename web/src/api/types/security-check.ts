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
