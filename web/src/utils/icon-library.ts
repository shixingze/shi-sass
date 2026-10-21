import type { Component } from 'vue'

/**
 * Ant Design 图标库(`@ant-design/icons-vue`)按需加载。
 *
 * 图标有 800+ 个组件,静态 `import *` 会全部进主包,所以统一走动态 import,
 * 构建产物里是独立 chunk:图标选择器面板打开时、或侧栏真的用到了图标时才拉。
 */
let cache: Record<string, Component> | null = null
let pending: Promise<Record<string, Component>> | null = null

/** 已加载的图标;没加载过就是空对象(调用方自己决定要不要 await load)。 */
export function loadedIcons(): Record<string, Component> {
  return cache ?? {}
}

/** 加载(并缓存)整份图标表,key 是组件名,例如 SettingOutlined。 */
export function loadIconLibrary(): Promise<Record<string, Component>> {
  if (cache) return Promise.resolve(cache)
  pending ??= import('@ant-design/icons-vue').then((mod) => {
    const map: Record<string, Component> = {}
    for (const [name, value] of Object.entries(mod)) {
      // 只保留真正的图标组件:Outlined / Filled / TwoTone 三种风格
      if (/^[A-Z][A-Za-z0-9]*(Outlined|Filled|TwoTone)$/.test(name)) map[name] = value as Component
    }
    cache = map
    pending = null
    return map
  })
  return pending
}

/** 按名字取图标组件(没加载或名字不认识就返回 undefined,由调用方兜底)。 */
export function findIcon(name?: string | null): Component | undefined {
  const key = name?.trim()
  return key ? cache?.[key] : undefined
}
