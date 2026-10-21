import { ApiError } from '@/api'
import { msg } from './message'

/** 统一的错误提示:带上 traceId,便于对照后端日志。 */
export function reportError(error: unknown): void {
  if (error instanceof ApiError) {
    msg.error(error.message, error.traceId)
  } else {
    msg.error('请求失败')
  }
}
