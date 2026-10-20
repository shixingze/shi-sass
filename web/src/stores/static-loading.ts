import { defineStore } from 'pinia'
import { ref } from 'vue'

/**
 * 首屏静态资源加载状态。
 *
 * 设计思路:
 * - 骨架 DOM 由 index.html 直接内联,不依赖 JS 也能渲染(Vite 解析 index.html 之前
 *   的那段 CSS/HTML 已经送达浏览器),解决冷启动白屏。
 * - 真正的隐藏动作由 App.vue 的 onMounted 触发,保证 Vue 接管渲染后才让骨架淡出,
 *   不会与首帧的 RouterView 闪烁打架。
 *
 * 调用方式:
 *   const s = useStaticLoadingStore()
 *   s.hide()   // 淡出
 *   s.show()   // 调试时手动重新显示
 */
export const useStaticLoadingStore = defineStore('staticLoading', () => {
  const visible = ref(true)
  let element: HTMLElement | null = null

  function getElement(): HTMLElement | null {
    if (typeof document === 'undefined') return null
    if (element && element.isConnected) return element
    element = document.getElementById('static-loading')
    return element
  }

  function applyDOM(next: boolean) {
    const el = getElement()
    if (!el) return
    el.style.opacity = next ? '1' : '0'
    el.style.pointerEvents = next ? 'auto' : 'none'
    // 淡出动画结束后从布局中移除(也防止它拦截事件)
    if (!next) {
      const remove = () => {
        if (el && el.style.opacity === '0') {
          el.style.display = 'none'
        }
      }
      el.addEventListener('transitionend', remove, { once: true })
      // 兜底:如果 transitionend 没触发,150ms 后强制隐藏
      setTimeout(remove, 300)
    } else {
      el.style.display = ''
    }
  }

  function hide() {
    if (!visible.value) return
    visible.value = false
    applyDOM(false)
  }

  function show() {
    visible.value = true
    applyDOM(true)
  }

  return { visible, show, hide }
})