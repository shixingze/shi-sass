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
