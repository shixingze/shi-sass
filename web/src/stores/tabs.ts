import { defineStore } from 'pinia'
import { ref, watch } from 'vue'

export interface TabItem {
  /** 路由 path 作为唯一标识 */
  path: string
  /** tab 上显示的标题 */
  title: string
  /** 是否固定不可关闭(首页 dashboard) */
  affix?: boolean
}

const STORAGE_KEY = 'shi.tabs.v1'

const DEFAULT_LIST: TabItem[] = [{ path: '/dashboard', title: '概览', affix: true }]

function load(): { list: TabItem[]; active: string } | null {
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    if (!raw) return null
    const parsed = JSON.parse(raw) as { list?: TabItem[]; active?: string }
    if (!parsed || !Array.isArray(parsed.list)) return null
    /** 永远保证 dashboard 存在且最前 */
    const list = parsed.list.filter((t) => !t.affix)
    list.unshift(DEFAULT_LIST[0])
    return { list, active: parsed.active ?? '/dashboard' }
  } catch {
    return null
  }
}

const initial = load()

/**
 * 路由标签页状态。
 * - 默认含 dashboard(affix);
 * - 持久化由主题设置中的"标签页持久化"开关决定。
 */
export const useTabsStore = defineStore('tabs', () => {
  const persist = ref(true)
  const list = ref<TabItem[]>(initial?.list ?? DEFAULT_LIST.slice())
  const active = ref<string>(initial?.active ?? '/dashboard')

  function add(tab: TabItem) {
    if (list.value.some((t) => t.path === tab.path)) return
    list.value.push(tab)
  }

  function remove(path: string) {
    const idx = list.value.findIndex((t) => t.path === path)
    if (idx === -1) return
    if (list.value[idx].affix) return
    list.value.splice(idx, 1)
  }

  function removeOthers(path: string) {
    list.value = list.value.filter((t) => t.affix || t.path === path)
  }

  function removeAll() {
    list.value = list.value.filter((t) => t.affix)
  }

  function setActive(path: string) {
    active.value = path
  }

  function reset() {
    list.value = DEFAULT_LIST.slice()
    active.value = '/dashboard'
  }

  /**
   * 只保留 allowed 里的标签(固定的 dashboard 除外)。
   * 用于两种场景:换账号/换租户登录后清掉上一个人的标签;权限被收回后,已打开的页面不该继续留在标签栏。
   * 当前标签被裁掉时只挪 active、不跳转:此时页面已经无权访问,去向由上层的权限失效处理决定(通常是 403)。
   */
  function prune(allowed: Set<string>) {
    const kept = list.value.filter((t) => t.affix || allowed.has(t.path))
    if (kept.length === list.value.length) return
    list.value = kept
    if (!kept.some((t) => t.path === active.value)) {
      active.value = kept[0]?.path ?? active.value
    }
  }

  function setPersist(v: boolean) {
    persist.value = v
    if (!v) {
      try {
        localStorage.removeItem(STORAGE_KEY)
      } catch {
        /* ignore */
      }
    }
  }

  watch(
    [list, active],
    ([l, a]) => {
      if (!persist.value) return
      try {
        localStorage.setItem(STORAGE_KEY, JSON.stringify({ list: l, active: a }))
      } catch {
        /* ignore */
      }
    },
    { deep: true },
  )

  return { list, active, persist, add, remove, removeOthers, removeAll, setActive, reset, prune, setPersist }
})
