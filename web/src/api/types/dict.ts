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
