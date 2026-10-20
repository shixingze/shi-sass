/**
 * 登录后跳转目标只允许站内路径,防止开放重定向:
 * 必须以单个 "/" 开头,不能是 "//host"、"/\\host" 或带协议的地址。
 */
export function safeRedirect(value: unknown, fallback = '/'): string {
  if (typeof value !== 'string') return fallback
  if (!value.startsWith('/') || value.startsWith('//') || value.startsWith('/\\')) return fallback
  if (value.includes('://') || /[\r\n]/.test(value)) return fallback
  return value
}
