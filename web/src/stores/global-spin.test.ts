import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { useGlobalSpinStore } from './global-spin'

beforeEach(() => {
  vi.useFakeTimers()
  setActivePinia(createPinia())
})

describe('globalSpin store', () => {
  it('opens and stays open until close() is called', () => {
    const store = useGlobalSpinStore()
    expect(store.spinning).toBe(false)

    store.show({ hint: '加载中' })
    expect(store.spinning).toBe(true)
    expect(store.hint).toBe('加载中')

    store.close()
    expect(store.spinning).toBe(false)
    expect(store.percent).toBe(0)
    expect(store.hint).toBe('')
  })

  it('auto animates percent from -10 to >120 and then closes by itself', () => {
    const store = useGlobalSpinStore()
    store.show({ auto: true })

    expect(store.spinning).toBe(true)
    // 打开时 percent 归零;自动动画从 -10 起步,前两个 tick 仍是负数,由组件侧 clamp 成 0% 显示
    expect(store.percent).toBe(0)

    // 推进到 1000ms(10 个 tick,每个 100ms):ptg = -10 + 50 = 40
    vi.advanceTimersByTime(1000)
    expect(store.percent).toBe(40)
    expect(store.spinning).toBe(true)

    // 再推进 2000ms:ptg = 40 + 100 = 140,越过 120 的那一拍自动关闭并归零
    vi.advanceTimersByTime(2000)
    expect(store.spinning).toBe(false)
    expect(store.percent).toBe(0)
  })

  it('updatePercent > 120 auto-closes', () => {
    const store = useGlobalSpinStore()
    store.show()
    store.updatePercent(50)
    expect(store.spinning).toBe(true)

    store.updatePercent(121)
    expect(store.spinning).toBe(false)
  })

  it('show() cancels the previous auto animation instead of stacking timers', () => {
    const store = useGlobalSpinStore()
    store.show({ auto: true })
    vi.advanceTimersByTime(300)
    expect(store.spinning).toBe(true)

    // 再 show 一次(手动模式):内部的 clearAuto 应该停掉上一个自动计时器
    store.show()
    expect(store.spinning).toBe(true)

    vi.advanceTimersByTime(5_000)
    // 旧的自动动画已取消:既不会自己关闭,也不会偷偷推高 percent
    expect(store.spinning).toBe(true)
    expect(store.percent).toBe(0)
  })
})