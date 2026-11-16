<script setup lang="ts">
import { computed, h, onMounted, ref, shallowRef, watch, type Component, type VNode } from 'vue'
import { RouterLink, RouterView, useRoute } from 'vue-router'
import { Breadcrumb, Layout, Menu } from 'ant-design-vue'
import { DashboardOutlined, SkinOutlined } from '@ant-design/icons-vue'
import type { MenuProps } from 'ant-design-vue'
import type { NavMenu } from '@/api'
import { APP_TITLE } from '@/config'
import { isRoutableMenu } from '@/router/menu-routes'
import { useAppStore } from '@/stores/app'
import { useAuthStore } from '@/stores/auth'
import { useThemeStore } from '@/stores/theme'
import { findIcon, loadIconLibrary } from '@/utils/icon-library'
import RouteTabs from '@/components/RouteTabs.vue'
import UserDropdown from '@/components/UserDropdown.vue'
import ThemeDrawer from '@/components/ThemeDrawer.vue'

const { Sider, Header, Content } = Layout

const title = APP_TITLE
const route = useRoute()
const app = useAppStore()
const auth = useAuthStore()
const theme = useThemeStore()

/**
 * 主题相关的 CSS 变量(--shi-primary / --shi-header-bg / data-theme)由 stores/theme 统一写入 DOM,
 * 这里只负责进入页面时恢复侧栏折叠状态。
 */
onMounted(() => {
  app.collapsed = theme.prefs.defaultCollapsed
})

type ItemType = NonNullable<MenuProps['items']>[number]

interface NavEntry {
  key: string
  label: string
  /** 目录没有路径 */
  path?: string
  /** Ant Design 图标组件名,例如 SettingOutlined;来自菜单表的 icon 字段 */
  icon?: string
  children?: NavEntry[]
}

/**
 * 侧栏 = 服务端返回的导航树(已经按权限、套餐、启用状态裁剪过;服务端对每个接口仍会重新校验)。
 * 隐藏的菜单(visible=false)有路由但不进侧栏;没有可显示子项的目录不显示;
 * 前端没有对应页面的菜单也不显示,保证侧栏里点得到的一定打得开。
 */
function toEntries(nodes: NavMenu[]): NavEntry[] {
  const entries: NavEntry[] = []
  for (const node of nodes) {
    if (node.type === 2) {
      if (node.visible && isRoutableMenu(node)) {
        entries.push({ key: `m${node.id}`, label: node.name, path: node.path, icon: node.icon ?? undefined })
      }
    } else {
      const children = toEntries(node.children)
      if (children.length > 0) {
        entries.push({ key: `m${node.id}`, label: node.name, icon: node.icon ?? undefined, children })
      }
    }
  }
  return entries
}

// 侧栏菜单:概览固定在最前,其余来自服务端导航树
const entries = computed<NavEntry[]>(() => [
  { key: 'dashboard', label: '概览', path: '/dashboard', icon: 'DashboardOutlined' },
  ...toEntries(auth.me?.menus ?? []),
])

/**
 * 图标是按名字存在菜单表里的,渲染时要换成组件。图标库整包很大,只有导航树里真的出现了图标才加载,
 * 加载完替换 iconMap 触发侧栏重算;还没加载完的那一下就先不显示图标(不阻塞首屏)。
 */
const iconMap = shallowRef<Record<string, Component>>({})

const hasIcon = (nodes: NavMenu[]): boolean =>
  nodes.some((node) => !!node.icon || hasIcon(node.children))

watch(
  () => hasIcon(auth.me?.menus ?? []),
  (need) => {
    if (!need || Object.keys(iconMap.value).length > 0) return
    void loadIconLibrary().then((map) => (iconMap.value = map))
  },
  { immediate: true },
)

/** 概览是前端写死的入口,图标也写死,不依赖图标库是否已经加载。 */
const FIXED_ICONS: Record<string, Component> = { DashboardOutlined }

/** 菜单项的 icon:antd 支持传函数,这里每次渲染现取组件;名字认不出来就当没有图标。 */
function iconOf(name?: string): (() => VNode) | undefined {
  if (!name) return undefined
  const hit = FIXED_ICONS[name] ?? findIcon(name)
  return hit ? () => h(hit) : undefined
}

function toItems(list: NavEntry[]): ItemType[] {
  return list.map((entry) =>
    entry.children
      ? { key: entry.key, label: entry.label, icon: iconOf(entry.icon), children: toItems(entry.children) }
      : {
          key: entry.key,
          label: h(RouterLink, { to: entry.path! }, () => entry.label),
          icon: iconOf(entry.icon),
        },
  )
}

const items = computed(() => toItems(entries.value))

function leaves(list: NavEntry[], out: NavEntry[] = []): NavEntry[] {
  for (const entry of list) {
    if (entry.children) leaves(entry.children, out)
    else out.push(entry)
  }
  return out
}

function directoryKeys(list: NavEntry[], out: string[] = []): string[] {
  for (const entry of list) {
    if (entry.children) {
      out.push(entry.key)
      directoryKeys(entry.children, out)
    }
  }
  return out
}

// 路径最长的匹配项胜出(/system/user 与 /system/users 这类前缀相近的菜单不会互相抢选中)
const selectedKeys = computed(() => {
  const hit = leaves(entries.value)
    .filter((e) => route.path === e.path || route.path.startsWith(e.path + '/'))
    .sort((a, b) => b.path!.length - a.path!.length)[0]
  return hit ? [hit.key] : []
})

/**
 * 顶栏面包屑 = 当前页面在菜单树里的层级:概览 / 系统管理 / 用户管理。
 * 「概览」是写死的入口,回首页用;目录本身没有路径,只作层级展示;最后一项是当前页(不可点)。
 * 路由不在菜单树里(理论上不会有,菜单才建路由)时退回 meta.title,保证顶栏不空。
 */
interface Crumb {
  name: string
  path?: string
}

const crumbs = computed<Crumb[]>(() => {
  const fallback: Crumb[] = [{ name: (route.meta.title as string | undefined) ?? '' }]
  const walk = (list: NavEntry[], trail: NavEntry[]): NavEntry[] | null => {
    for (const entry of list) {
      const next = [...trail, entry]
      if (entry.children?.length) {
        const hit = walk(entry.children, next)
        if (hit) return hit
      } else if (entry.path && (route.path === entry.path || route.path.startsWith(entry.path + '/'))) {
        return next
      }
    }
    return null
  }
  const chain = walk(entries.value, [])
  if (!chain?.length) return fallback
  const items: Crumb[] = chain.map((entry, index) => ({
    name: entry.label,
    path: index === 0 && entry.path ? entry.path : undefined,
  }))
  // 业务页前面补一个「概览」当首页入口(它本来就是侧栏第一项,不是菜单树里的祖先)
  if (chain[0]?.key !== 'dashboard') items.unshift({ name: '概览', path: '/dashboard' })
  return items
})

// 目录默认展开;用户手动收起的目录在导航树刷新(权限重载)后保持收起,新出现的目录才自动展开
const openKeys = ref<string[]>([])
const knownDirectories = new Set<string>()
watch(
  () => directoryKeys(entries.value),
  (keys) => {
    const added = keys.filter((key) => !knownDirectories.has(key))
    added.forEach((key) => knownDirectories.add(key))
    openKeys.value = [...openKeys.value.filter((key) => keys.includes(key)), ...added]
  },
  { immediate: true },
)
</script>

<template>
  <Layout class="shi-layout">
    <Sider
      v-model:collapsed="app.collapsed"
      collapsible
      :theme="theme.isDark ? 'dark' : 'light'"
      :width="200"
      :collapsed-width="64"
      class="shi-sider"
    >
      <div class="shi-logo" :class="{ 'is-collapsed': app.collapsed }">
        <svg
          :width="app.collapsed ? 28 : 30"
          :height="app.collapsed ? 28 : 30"
          :viewBox="`0 0 ${app.collapsed ? 28 : 30} ${app.collapsed ? 28 : 30}`"
          aria-hidden="true"
          class="shi-logo__svg"
        >
          <polygon
            :points="`${(app.collapsed ? 28 : 30) * 0.75},${(app.collapsed ? 28 : 30) * 0.25} ${app.collapsed ? 28 : 30},${app.collapsed ? 28 : 30} 0,${app.collapsed ? 28 : 30}`"
            fill="#42b883"
          />
          <polygon
            :points="`${(app.collapsed ? 28 : 30) * 0.75},${(app.collapsed ? 28 : 30) * 0.25} ${(app.collapsed ? 28 : 30) * 0.75},${(app.collapsed ? 28 : 30) * 0.75} ${(app.collapsed ? 28 : 30) * 0.625},${(app.collapsed ? 28 : 30) * 0.75}`"
            fill="#35495e"
          />
        </svg>
        <Transition name="fade">
          <span v-if="!app.collapsed" class="shi-logo__text">{{ title }}</span>
        </Transition>
      </div>
      <Menu
        v-model:open-keys="openKeys"
        :theme="theme.isDark ? 'dark' : 'light'"
        mode="inline"
        :selected-keys="selectedKeys"
        :items="items"
        class="shi-menu"
        data-testid="side-menu"
      />
    </Sider>
    <Layout>
      <Header class="shi-header">
        <div class="shi-header__left">
          <Breadcrumb class="shi-header__crumbs" data-testid="breadcrumb">
            <Breadcrumb.Item v-for="(crumb, index) in crumbs" :key="`${crumb.name}-${index}`">
              <RouterLink v-if="crumb.path && index < crumbs.length - 1" :to="crumb.path">{{ crumb.name }}</RouterLink>
              <span v-else :class="{ 'is-current': index === crumbs.length - 1 }">{{ crumb.name }}</span>
            </Breadcrumb.Item>
          </Breadcrumb>
        </div>
        <div class="shi-header__right">
          <!-- 白天 / 夜晚切换:图标表示"点了会去哪个模式" -->
          <button
            type="button"
            class="shi-header__icon-btn"
            :title="theme.isDark ? '切换到白天模式' : '切换到夜间模式'"
            :aria-label="theme.isDark ? '切换到白天模式' : '切换到夜间模式'"
            data-testid="theme-mode"
            @click="theme.toggleMode()"
          >
            <svg
              v-if="theme.isDark"
              class="shi-header__mode-icon"
              viewBox="0 0 24 24"
              width="20"
              height="20"
              fill="none"
              stroke="currentColor"
              stroke-width="1.8"
              stroke-linecap="round"
              aria-hidden="true"
            >
              <circle cx="12" cy="12" r="4" />
              <path d="M12 2.6v2M12 19.4v2M2.6 12h2M19.4 12h2M5.3 5.3l1.4 1.4M17.3 17.3l1.4 1.4M18.7 5.3l-1.4 1.4M6.7 17.3l-1.4 1.4" />
            </svg>
            <svg
              v-else
              class="shi-header__mode-icon"
              viewBox="0 0 24 24"
              width="20"
              height="20"
              fill="none"
              stroke="currentColor"
              stroke-width="1.8"
              stroke-linecap="round"
              stroke-linejoin="round"
              aria-hidden="true"
            >
              <path d="M20.5 14.6A8.5 8.5 0 0 1 9.4 3.5a8.6 8.6 0 1 0 11.1 11.1Z" />
            </svg>
          </button>
          <button
            type="button"
            class="shi-header__icon-btn"
            title="主题样式配置"
            aria-label="主题样式配置"
            data-testid="theme-btn"
            @click="theme.openDrawer()"
          >
            <SkinOutlined />
          </button>
          <UserDropdown />
        </div>
      </Header>
      <RouteTabs />
      <Content class="shi-content">
        <!--
          菜单上的 keepAlive 开关在这里生效:勾了的页面切走再回来保留状态(表单、滚动位置),
          没勾的照旧卸载。key 用路由路径,不同页面各自缓存;上限 10 个,避免长会话把内存吃满。
        -->
        <RouterView v-slot="{ Component, route }">
          <KeepAlive v-if="route.meta.keepAlive" :max="10">
            <component :is="Component" :key="route.path" />
          </KeepAlive>
          <component v-else :is="Component" />
        </RouterView>
      </Content>
    </Layout>
  </Layout>
  <ThemeDrawer />
</template>

<style scoped>
/*
 * 全局样式迁到 src/style/shi.css,这里只剩少数用 v-bind 读 store 的动态值。
 * 注意:scoped 会把 :root 加 [data-v-xxx],而 :root 是唯一的,变量定义只能放全局。
 */
.shi-header {
  height: v-bind('theme.prefs.headerHeight + "px"');
  background: var(--shi-header-bg, var(--shi-surface));
  transition: background-color 0.3s ease;
}
.shi-content {
  padding: v-bind('theme.prefs.contentPadding + "px"');
}
/* logo 区与顶栏等高:白底主题下两条底边线能接成一条,不会在 56px 处多出一截 */
.shi-logo {
  height: v-bind('theme.prefs.headerHeight + "px"');
}
/* 白天/夜晚图标:悬停时轻微转动,提示这是个可切换的开关 */
.shi-header__mode-icon {
  display: block;
  transition: transform 0.3s ease;
}
.shi-header__icon-btn:hover .shi-header__mode-icon {
  transform: rotate(20deg);
}
</style>
