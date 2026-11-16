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
