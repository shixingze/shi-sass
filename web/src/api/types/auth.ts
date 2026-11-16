export interface MeResp {
  userId: string
  username: string
  nickname: string
  /** 头像文件 ID(为空表示未设置),前端拼成 /api/v1/auth/avatar?v=<id>。 */
  avatar: string | null
  tenantId: string
  tenantCode: string | null
  tenantName: string | null
  deptId: string | null
  mustChangePassword: boolean
  /** 仅用于菜单/按钮显隐;服务端始终重新校验。 */
  permissions: string[]
  /** 用户可达的导航树(目录 + 菜单,不含按钮):侧栏与路由的唯一来源。 */
  menus: NavMenu[]
}

/** 导航树节点。type:1 目录 2 菜单;visible 为 false 的菜单有路由但不进侧栏。 */
export interface NavMenu {
  id: string
  parentId: string
  name: string
  type: number
  permission: string | null
  path: string | null
  component: string | null
  icon: string | null
  visible: boolean
  keepAlive: boolean
  children: NavMenu[]
}

export interface LoginReq {
  tenantCode: string
  username: string
  password: string
}

/** 登录页租户下拉项:只有编码和名称,未登录即可获取。 */
export interface TenantOption {
  code: string
  name: string
}

export interface ChangePasswordReq {
  oldPassword: string
  newPassword: string
}

/** 当前登录用户的个人资料。邮箱与手机号由后端按分级脱敏输出。 */
export interface ProfileResp {
  userId: string
  username: string
  nickname: string
  /** 头像文件 ID(为空表示未设置)。 */
  avatar: string | null
  email: string | null
  mobile: string | null
  tenantName: string | null
  deptName: string | null
  lastLoginAt: string | null
}

/** 只提交需要修改的字段;null/undefined 表示不修改,空字符串表示清空。 */
export interface ProfileUpdateReq {
  nickname?: string
  email?: string
  mobile?: string
}
