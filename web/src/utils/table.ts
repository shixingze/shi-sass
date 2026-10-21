import type { TablePaginationConfig } from 'ant-design-vue'

/** 列表页的查询状态只关心当前页码与每页条数,其余条件由各页面自己定义。 */
export interface TableQuery {
  page: number
  size: number
}

/**
 * 列表页统一分页配置:分页固定在表格底部,可切换每页条数,总计用中文表达。
 * 页面上统一写成 `:pagination="tablePagination(query, total)"`,不要在页面里各写一套。
 */
export function tablePagination(query: TableQuery, total: number): TablePaginationConfig {
  return {
    current: query.page,
    pageSize: query.size,
    total,
    showSizeChanger: true,
    pageSizeOptions: ['10', '20', '50', '100'],
    showTotal: (t: number) => `共 ${t} 条`,
  }
}
