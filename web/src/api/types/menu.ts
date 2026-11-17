/** 可授权的菜单/权限点(平铺,按 parentId 组树)。type:1 目录 2 菜单 3 按钮。 */
export interface MenuNodeResp {
  id: string
  parentId: string
  name: string
  type: number
  permission: string | null
  sort: number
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
  /** 贡献该菜单的插件标识;核心内置菜单为 null */
  pluginId: string | null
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
