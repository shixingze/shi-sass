/**
 * 后端时间是不带时区的 UTC(例如 2026-10-18T21:03:04.123),按 UTC 解析后用浏览器本地时区显示。
 */
export function formatTime(value: string | null | undefined): string {
  if (!value) return '-'
  const date = new Date(/[zZ]|[+-]\d\d:?\d\d$/.test(value) ? value : `${value}Z`)
  if (Number.isNaN(date.getTime())) return value
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}`
}

export const DATA_SCOPE_LABELS: Record<number, string> = {
  1: '全部数据',
  2: '本部门及以下',
  3: '仅本部门',
  4: '仅本人',
  5: '自定义部门',
}

/** 把浏览器本地时间(如 2026-10-19T08:00:00)转成 ISO-8601 时刻,作为审计查询的 from / to。 */
export function toInstant(localDateTime: string | null | undefined): string | undefined {
  if (!localDateTime) return undefined
  const date = new Date(localDateTime)
  return Number.isNaN(date.getTime()) ? undefined : date.toISOString()
}

export const OP_TYPE_LABELS: Record<number, string> = { 1: '新增', 2: '修改', 3: '删除', 4: '其他' }

/**
 * 后端的 UTC 时间(如 2026-10-18T21:03:04.123)→ 日期选择器需要的本地时间字符串(2026-10-19 05:03:04)。
 * 配合 `DatePicker` 的 value-format="YYYY-MM-DD HH:mm:ss" 使用。
 */
export function utcToLocalInput(value: string | null | undefined): string {
  if (!value) return ''
  const date = new Date(/[zZ]|[+-]\d\d:?\d\d$/.test(value) ? value : `${value}Z`)
  if (Number.isNaN(date.getTime())) return ''
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`
}

/** 本地时间字符串(2026-10-19 05:03:04)→ 后端需要的 UTC 时间(不带时区)。空值返回 undefined。 */
export function localInputToUtc(value: string | null | undefined): string | undefined {
  if (!value) return undefined
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? undefined : date.toISOString().slice(0, 19)
}

export const MENU_TYPE_LABELS: Record<number, string> = { 1: '目录', 2: '菜单', 3: '按钮' }

/** 字节数 → 易读大小(后端 long 序列化为字符串,这里统一转成数字)。 */
export function formatBytes(value: string | number | null | undefined): string {
  const bytes = Number(value ?? 0)
  if (!Number.isFinite(bytes) || bytes <= 0) return '-'
  const units = ['B', 'KB', 'MB', 'GB', 'TB']
  let size = bytes
  let index = 0
  while (size >= 1024 && index < units.length - 1) {
    size /= 1024
    index += 1
  }
  const text = index === 0 || size >= 10 ? String(Math.round(size)) : size.toFixed(1)
  return `${text} ${units[index]}`
}
