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
