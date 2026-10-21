import { defineStore } from 'pinia'
import { ref } from 'vue'

/**
 * 全局加载状态。组件挂在 App.vue 根节点,任意位置通过 useGlobalSpin() 调用即可。
 *
 * 设计取舍:
 * - 只暴露 show/close/updatePercent 三个动作 + 一个 hint(可选提示文本),不暴露原始百分比,
 *   避免外部逻辑既要管动画又要管状态。
 * - percent 默认由组件接管动画;调用方也可以通过 updatePercent 强制指定(例如上传进度)。
 */
export const useGlobalSpinStore = defineStore('globalSpin', () => {
  const spinning = ref(false)
  const percent = ref(0)
  const hint = ref('')
  let autoTimer: ReturnType<typeof setInterval> | null = null

  function clearAuto() {
    if (autoTimer) {
      clearInterval(autoTimer)
      autoTimer = null
    }
  }

  /** 打开全屏加载;若指定 auto,会自动播放一段模拟进度直到 120% 后关闭。 */
  function show(options?: { hint?: string; auto?: boolean }) {
    clearAuto()
    spinning.value = true
    percent.value = 0
    hint.value = options?.hint ?? ''

    if (options?.auto) {
      let ptg = -10
      autoTimer = setInterval(() => {
        ptg += 5
        percent.value = ptg
        if (ptg > 120) {
          close()
        }
      }, 100)
    }
  }

  /** 由调用方主动推动进度(0~120,>120 自动关闭)。 */
  function updatePercent(value: number) {
    percent.value = value
    if (value > 120) {
      close()
    }
  }

  function close() {
    clearAuto()
    spinning.value = false
    percent.value = 0
    hint.value = ''
  }

  return { spinning, percent, hint, show, updatePercent, close }
})