import { ApiError } from '@/api'
import { message } from 'ant-design-vue'

/** 统一的错误提示:带上 traceId,便于对照后端日志。 */
export function reportError(error: unknown): void {
  if (error instanceof ApiError) {
    message.error(`${error.message}${error.traceId ? `(${error.traceId})` : ''}`)
  } else {
    message.error('请求失败')
  }
}
