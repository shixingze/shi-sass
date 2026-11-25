/**
 * 与后端 /api/v1 对应的请求/响应类型,按业务域分文件(与后端 dto 子包一一对应)。
 * Long 型 ID 一律是字符串,前端不得当作 number 处理。
 */

export type * from './common'
export type * from './auth'
export type * from './dept'
export type * from './user'
export type * from './role'
export type * from './menu'
export type * from './config'
export type * from './dict'
export type * from './job'
export type * from './audit'
export type * from './security-check'
export type * from './tenant'
export type * from './file'
export type * from './plugin-demo'
export type * from './workflow'
