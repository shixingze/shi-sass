export interface RoleBrief {
  id: string
  code: string
  name: string
  status: number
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
