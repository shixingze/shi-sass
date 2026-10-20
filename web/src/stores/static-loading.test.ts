import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { useStaticLoadingStore } from './static-loading'

beforeEach(() => {
  document.body.innerHTML = ''
  setActivePinia(createPinia())
})

describe('staticLoading store', () => {
  it('starts visible and is hidden via the DOM when hide() is called', () => {
    const el = document.createElement('div')
    el.id = 'static-loading'
    document.body.appendChild(el)
    el.style.transition = 'none' // 关闭过渡,jsdom 不会真的等 transitionend

    const store = useStaticLoadingStore()
    expect(store.visible).toBe(true)

    store.hide()
    expect(store.visible).toBe(false)
    expect(el.style.opacity).toBe('0')
    expect(el.style.pointerEvents).toBe('none')
  })

  it('hides by removing the element from layout after a safety timeout', () => {
    vi.useFakeTimers()
    const el = document.createElement('div')
    el.id = 'static-loading'
    document.body.appendChild(el)

    const store = useStaticLoadingStore()
    store.hide()

    vi.advanceTimersByTime(300)
    expect(el.style.display).toBe('none')
  })

  it('show() brings the DOM back', () => {
    const el = document.createElement('div')
    el.id = 'static-loading'
    el.style.display = 'none'
    document.body.appendChild(el)

    const store = useStaticLoadingStore()
    store.show()
    expect(store.visible).toBe(true)
    expect(el.style.opacity).toBe('1')
    expect(el.style.display).toBe('')
  })

  it('idempotent hide() does nothing after the first call', () => {
    const el = document.createElement('div')
    el.id = 'static-loading'
    el.style.opacity = '0.5' // 标记为被 hide() 改过
    document.body.appendChild(el)

    const store = useStaticLoadingStore()
    store.hide()
    el.style.opacity = '0'

    store.hide() // 第二次不应再次走 DOM 逻辑
    // opacity 不会被改写
    expect(el.style.opacity).toBe('0')
  })

  it('works in non-DOM environments (SSR-style) without throwing', () => {
    const originalGet = document.getElementById.bind(document)
    vi.spyOn(document, 'getElementById').mockReturnValue(null)
    const store = useStaticLoadingStore()
    expect(() => store.hide()).not.toThrow()
    expect(() => store.show()).not.toThrow()
    document.getElementById = originalGet
  })
})