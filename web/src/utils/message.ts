/**
 * 统一的消息提示,基于 ant-design-vue 的 message。
 *
 * 历史:这个文件本来基于 naive-ui 的 createDiscreteApi,后来项目决定去除
 * naive-ui 依赖,改为直接用 ant-design-vue 的 message。
 *
 * API 保持稳定:对外暴露 success / error / warning / info,与原 naiveMsg
 * 同名同参,调用方零改动可平滑迁移。
 */

import { message } from 'ant-design-vue'

/** 错误信息后缀 traceId, 与原来格式一致:`message(traceId)`。 */
function formatError(msg: string, traceId?: string): string {
  return traceId ? `${msg}(${traceId})` : msg
}

/**
 * 静默绑定 App 上下文(如果用了 a-app 包裹,message 会自动挂在里面)。
 * 没有 a-app 时也能工作(走全局静态调用),所以失败也无所谓。
 */
message.config({
  duration: 3,
  maxCount: 3,
})

export const msg = {
  success(content: string): void {
    message.success(content)
  },
  error(content: string, traceId?: string): void {
    message.error(formatError(content, traceId))
  },
  warning(content: string): void {
    message.warning(content)
  },
  info(content: string): void {
    message.info(content)
  },
}
