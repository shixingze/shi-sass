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

/** 左侧菜单(侧栏)颜色组的字段。值取 null 表示"跟随默认",由 CSS 里的派生值决定(随主题色/昼夜自动变) */
export type MenuField = 'bg' | 'text' | 'textHover' | 'hoverBg' | 'activeBg' | 'activeText' | 'border'
export type MenuPrefs = Record<MenuField, string | null>

export const EMPTY_MENU: MenuPrefs = {
  bg: null,
  text: null,
  textHover: null,
  hoverBg: null,
  activeBg: null,
  activeText: null,
  border: null,
}

/** 字段 → 写入 <html> 的 CSS 变量名 */
const MENU_VARS: Record<MenuField, string> = {
  bg: '--shi-sider-bg',
  text: '--shi-sider-text',
  textHover: '--shi-sider-text-hover',
  hoverBg: '--shi-sider-hover-bg',
  activeBg: '--shi-sider-active-bg',
  activeText: '--shi-sider-active-text',
  border: '--shi-sider-border',
}

function parseHex(hex: string): [number, number, number] | null {
  const h = hex.trim().replace(/^#/, '')
  if (h.length === 3) {
    return [parseInt(h[0] + h[0], 16), parseInt(h[1] + h[1], 16), parseInt(h[2] + h[2], 16)]
  }
  if (h.length === 6) {
    return [parseInt(h.slice(0, 2), 16), parseInt(h.slice(2, 4), 16), parseInt(h.slice(4, 6), 16)]
  }
  return null
}

function toHex(n: number): string {
  return Math.round(Math.min(255, Math.max(0, n)))
    .toString(16)
    .padStart(2, '0')
}

/** 把 alpha 透明的 fg 叠在 base 上,算出等效不透明 hex(input[type=color] 只认 hex) */
export function mixHex(fg: string, alpha: number, base: string): string {
  const f = parseHex(fg)
  const b = parseHex(base)
  if (!f || !b) return fg
  return `#${toHex(f[0] * alpha + b[0] * (1 - alpha))}${toHex(f[1] * alpha + b[1] * (1 - alpha))}${toHex(f[2] * alpha + b[2] * (1 - alpha))}`
}

/**
 * 各字段在"跟随默认"时的实际颜色。
 * 侧栏悬浮/选中默认由主题色派生,所以这里要带上 primary 才能算出等效 hex。
 */
export function defaultMenuColors(mode: ThemeMode, primary: string): Record<MenuField, string> {
  if (mode === 'dark') {
    return {
      bg: '#0e1116',
      text: mixHex('#ffffff', 0.66, '#0e1116'),
      textHover: '#ffffff',
      hoverBg: mixHex(primary, 0.24, '#0e1116'),
      activeBg: primary,
      activeText: '#ffffff',
      border: '#1f242b',
    }
  }
  return {
    bg: '#ffffff',
    text: '#5b6472',
    textHover: '#1f2329',
    hoverBg: mixHex(primary, 0.14, '#ffffff'),
    activeBg: primary,
    activeText: '#ffffff',
    border: '#eef0f4',
  }
}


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
  /** 全局圆角基准 (px, 0–16):推导 sm/lg,并同步给 antd token */
  radius: number
  /** 顶部 Topbar 背景色 */
  headerBg: string
  /** 左侧菜单颜色组;字段为 null 表示跟随默认(随主题色、昼夜自动变) */
  menu: MenuPrefs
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
  radius: 6,
  headerBg: MODE_DEFAULT_HEADER_BG.light,
  menu: { ...EMPTY_MENU },
}

function load(): ThemePrefs {
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    if (!raw) return { ...DEFAULTS, menu: { ...EMPTY_MENU } }
    const parsed = JSON.parse(raw) as Partial<ThemePrefs>
    // menu 是老版本存储里没有的新字段,浅合并补齐缺省键,避免 undefined 让 applyToDocument 报错
    return { ...DEFAULTS, ...parsed, menu: { ...EMPTY_MENU, ...(parsed.menu ?? {}) } }
  } catch {
    return { ...DEFAULTS, menu: { ...EMPTY_MENU } }
  }
}

/** 圆角档位:基准值推导出小/大/极小,antd token 与自定义 CSS 共用同一套数字 */
export interface RadiusScale {
  base: number
  sm: number
  xs: number
  lg: number
}

export function radiusScale(base: number): RadiusScale {
  const b = Math.min(16, Math.max(0, Math.round(base)))
  return {
    base: b,
    sm: Math.max(0, b - 2),
    xs: Math.max(0, b - 4),
    lg: b + 2,
  }
}

export const useThemeStore = defineStore('theme', () => {  const prefs = ref<ThemePrefs>(load())
  const drawerOpen = ref(false)

  const preset = computed<ThemePreset>(
    () => THEME_PRESETS.find((t) => t.key === prefs.value.themeKey) ?? THEME_PRESETS[0],
  )
  const isDark = computed(() => prefs.value.mode === 'dark')
  /** 当前圆角档位,组件里要用数值(如 antd token)时读这个 */
  const radius = computed(() => radiusScale(prefs.value.radius))

  function setPrefs(patch: Partial<ThemePrefs>) {
    prefs.value = { ...prefs.value, ...patch }
  }

  /** 改左侧菜单颜色组的若干字段(传 null 表示该字段回到"跟随默认") */
  function setMenu(patch: Partial<MenuPrefs>) {
    prefs.value = { ...prefs.value, menu: { ...prefs.value.menu, ...patch } }
  }

  /** 整个颜色组回到跟随默认 */
  function resetMenu() {
    prefs.value = { ...prefs.value, menu: { ...EMPTY_MENU } }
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
    prefs.value = { ...DEFAULTS, menu: { ...EMPTY_MENU } }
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

    // 全局圆角:写四个档位变量,antd 的 borderRadius token 在 App.vue 里读同一份数值
    const r = radius.value
    root.style.setProperty('--shi-radius', `${r.base}px`)
    root.style.setProperty('--shi-radius-sm', `${r.sm}px`)
    root.style.setProperty('--shi-radius-xs', `${r.xs}px`)
    root.style.setProperty('--shi-radius-lg', `${r.lg}px`)

    // 左侧菜单颜色组:有自定义值才写内联变量(内联优先于 :root 与 [data-theme='dark']),
    // 为 null 时 removeProperty,让 CSS 里的默认值(含随主题色的派生值、昼夜切换)继续生效。
    for (const key of Object.keys(MENU_VARS) as MenuField[]) {
      const value = prefs.value.menu[key]
      if (value) root.style.setProperty(MENU_VARS[key], value)
      else root.style.removeProperty(MENU_VARS[key])
    }
  }

  watch(
    [preset, radius, () => prefs.value.headerBg, () => prefs.value.mode, () => prefs.value.menu],
    applyToDocument,
    { immediate: true, deep: true },
  )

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
    radius,
    drawerOpen,
    setPrefs,
    setMenu,
    resetMenu,
    setMode,
    toggleMode,
    reset,
    openDrawer,
    closeDrawer,
  }
})
