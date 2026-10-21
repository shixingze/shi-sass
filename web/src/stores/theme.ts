import { defineStore } from 'pinia'
import { computed, ref, watch } from 'vue'

export type ThemeKey = 'green' | 'blue' | 'purple' | 'orange' | 'red' | 'teal'

/** 白天 / 夜晚两套主题 */
export type ThemeMode = 'light' | 'dark'

export interface ThemePreset {
  key: ThemeKey
  name: string
  /** 主色;同时也是 tabs / 菜单激活 / logo 强调色 */
  primary: string
  /** 菜单激活态的主色,深底需要稍亮一些,可以与 primary 不同 */
  primaryAccent: string
}

/** 预置主题。primaryAccent 在深色侧栏上读取效果更好。 */
export const THEME_PRESETS: ThemePreset[] = [
  { key: 'green',  name: '绿',   primary: '#42b883', primaryAccent: '#42b883' },
  { key: 'blue',   name: '湛蓝',     primary: '#3b82f6', primaryAccent: '#4096ff' },
  { key: 'purple', name: '深紫',     primary: '#8b5cf6', primaryAccent: '#a87ffa' },
  { key: 'orange', name: '暖橙',     primary: '#f59e0b', primaryAccent: '#fbbf24' },
  { key: 'red',    name: '朱红',     primary: '#ef4444', primaryAccent: '#f87171' },
  { key: 'teal',   name: '青蓝',     primary: '#14b8a6', primaryAccent: '#2dd4bf' },
]

const STORAGE_KEY = 'shi.theme.v1'

export interface ThemePrefs {
  /** 白天 / 夜晚 */
  mode: ThemeMode
  /** 当前主题 key */
  themeKey: ThemeKey
  /** 是否默认折叠侧栏 */
  defaultCollapsed: boolean
  /** 标签页是否持久化(刷新后保留打开的 tab) */
  persistTabs: boolean
  /** 顶栏高度 (px, 40–64) */
  headerHeight: number
  /** 内容区域内边距 (px, 8–48) */
  contentPadding: number
  /** 顶部 Topbar 背景色 */
  headerBg: string
}

/** 两套主题各自的顶栏默认底色:切换白天/夜晚时,只替换仍是"默认色"的顶栏,自定义颜色保留 */
export const MODE_DEFAULT_HEADER_BG: Record<ThemeMode, string> = {
  light: '#ffffff',
  dark: '#14171c',
}

const DEFAULTS: ThemePrefs = {
  mode: 'light',
  themeKey: 'green',
  defaultCollapsed: false,
  persistTabs: true,
  headerHeight: 48,
  contentPadding: 24,
  headerBg: MODE_DEFAULT_HEADER_BG.light,
}

function load(): ThemePrefs {
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    if (!raw) return { ...DEFAULTS }
    const parsed = JSON.parse(raw) as Partial<ThemePrefs>
    return { ...DEFAULTS, ...parsed }
  } catch {
    return { ...DEFAULTS }
  }
}

export const useThemeStore = defineStore('theme', () => {
  const prefs = ref<ThemePrefs>(load())
  const drawerOpen = ref(false)

  const preset = computed<ThemePreset>(
    () => THEME_PRESETS.find((t) => t.key === prefs.value.themeKey) ?? THEME_PRESETS[0],
  )
  const isDark = computed(() => prefs.value.mode === 'dark')

  function setPrefs(patch: Partial<ThemePrefs>) {
    prefs.value = { ...prefs.value, ...patch }
  }

  /** 切换白天 / 夜晚:顶栏底色只有在还是旧模式的默认值时才跟着换,用户自选的色不动 */
  function setMode(mode: ThemeMode) {
    const prev = prefs.value.mode
    if (prev === mode) return
    const next: Partial<ThemePrefs> = { mode }
    if (prefs.value.headerBg === MODE_DEFAULT_HEADER_BG[prev]) next.headerBg = MODE_DEFAULT_HEADER_BG[mode]
    prefs.value = { ...prefs.value, ...next }
  }

  function toggleMode() {
    setMode(isDark.value ? 'light' : 'dark')
  }

  function reset() {
    prefs.value = { ...DEFAULTS }
  }

  function openDrawer() {
    drawerOpen.value = true
  }
  function closeDrawer() {
    drawerOpen.value = false
  }

  /**
   * 把主题写到 DOM:颜色变量给 CSS 用,data-theme 给深色选择器用。
   * 放在 store 里统一处理,避免布局组件、抽屉各写一份。
   */
  function applyToDocument() {
    if (typeof document === 'undefined') return
    const root = document.documentElement
    root.style.setProperty('--shi-primary', preset.value.primary)
    root.style.setProperty('--shi-header-bg', prefs.value.headerBg)
    root.dataset.theme = prefs.value.mode
  }

  watch([preset, () => prefs.value.headerBg, () => prefs.value.mode], applyToDocument, { immediate: true })

  // 持久化
  watch(
    prefs,
    (v) => {
      try {
        localStorage.setItem(STORAGE_KEY, JSON.stringify(v))
      } catch {
        /* 忽略存储错误 */
      }
    },
    { deep: true },
  )

  return {
    prefs,
    preset,
    isDark,
    drawerOpen,
    setPrefs,
    setMode,
    toggleMode,
    reset,
    openDrawer,
    closeDrawer,
  }
})
