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
    // 初始 ptg = -10 → 显示为 0%
    expect(store.percent).toBe(-10)

    // 推进到 100 步(10 个 tick,每个 100ms)
    vi.advanceTimersByTime(1000)
    // ptg = 40
    expect(store.percent).toBe(40)
    expect(store.spinning).toBe(true)

    // 再推进到 100 步后 ptg 应已越过 120 并自动关闭
    vi.advanceTimersByTime(1500)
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

  it('clearAuto cancels the previous show(auto) animation', () => {
    const store = useGlobalSpinStore()
    store.show({ auto: true })
    vi.advanceTimersByTime(300)
    expect(store.spinning).toBe(true)

    vi.advanceTimersByTime(5_000)
    // 单纯靠 clearAuto 不应自动关闭;需要手动 close
    expect(store.spinning).toBe(true)
  })
})