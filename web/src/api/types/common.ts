/** 分页响应,page 从 1 开始。 */
export interface PageResult<T> {
  records: T[]
  total: number
  page: number
  size: number
}
