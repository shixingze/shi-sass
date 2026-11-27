<script setup lang="ts">
import { computed, h, onBeforeUnmount, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Dropdown, Menu } from 'ant-design-vue'
import type { MenuProps } from 'ant-design-vue'
import { CloseCircleOutlined, CloseOutlined, DeleteOutlined, MoreOutlined } from '@ant-design/icons-vue'
import type { NavMenu } from '@/api'
import { isRoutableMenu } from '@/router/menu-routes'
import { useAuthStore } from '@/stores/auth'
import { useTabsStore } from '@/stores/tabs'

const route = useRoute()
const router = useRouter()
const tabs = useTabsStore()
const auth = useAuthStore()

/** 哪些路径不计入 tabs:登录、修改密码、403/404、布局根与重定向等 */
function isTrackable(path: string): boolean {
  if (!path) return false
  if (path === '/' || path === '/login' || path === '/change-password' || path === '/403') return false
  // 404 兜底路由 path 是 /:pathMatch(.*)*,这里以前端判断不出,但 path 由真实 URL 命中,因此单看具体地址即可
  return true
}

function titleOf(r: typeof route): string {
  const t = r.meta?.title
  return typeof t === 'string' && t.trim() ? t : (r.path.split('/').pop() || r.path)
}

const scrollEl = ref<HTMLElement | null>(null)

function scrollActiveIntoView() {
  const root = scrollEl.value
  if (!root) return
  const el = root.querySelector<HTMLElement>(`.shi-tab.is-active`)
  // 部分环境没有实现 scrollIntoView,这里做能力检测避免抛错
  if (el && typeof el.scrollIntoView === 'function') {
    el.scrollIntoView({ block: 'nearest', inline: 'nearest', behavior: 'smooth' })
  }
}

// 路由变化 → 追加 / 切激活;后续从 store 改 active 时(用户点击)不重复 add
watch(
  () => route.path,
  (path) => {
    if (!isTrackable(path)) {
      tabs.setActive(path)
      scrollActiveIntoView()
      return
    }
    tabs.add({ path, title: titleOf(route) })
    tabs.setActive(path)
    scrollActiveIntoView()
  },
  { immediate: true },
)

/**
 * 标签里只允许出现当前用户可达的页面:权限被收回、或换账号登录后,
 * 已经无权访问的标签要跟着消失(否则点进去就是 403)。
 */
watch(
  () => auth.me?.menus,
  (menus) => {
    const allowed = new Set<string>(['/dashboard'])
    const walk = (nodes: NavMenu[]) => {
      for (const node of nodes) {
        if (isRoutableMenu(node)) allowed.add(node.path)
        walk(node.children)
      }
    }
    walk(menus ?? [])
    tabs.prune(allowed)
  },
  { immediate: true },
)

// 监听 list 变化,激活 key 也可能由主动 remove 触发,要保证 active 仍指向有效 tab
watch(
  () => tabs.list.map((t) => t.path),
  () => {
    if (!tabs.list.some((t) => t.path === tabs.active)) {
      const last = tabs.list[tabs.list.length - 1]
      if (last) {
        tabs.setActive(last.path)
        router.replace(last.path)
      }
    }
  },
)

function go(path: string) {
  if (path === tabs.active) return
  router.push(path)
}

function close(path: string, e: MouseEvent) {
  e.stopPropagation()
  if (path === tabs.active) {
    // 关闭当前:跳到前一个(或下一个);最后一个 affix 不会被关,所以这种情况不发生
    const idx = tabs.list.findIndex((t) => t.path === path)
    const next = tabs.list[idx - 1] ?? tabs.list[idx + 1]
    tabs.remove(path)
    if (next && !next.affix) {
      router.replace(next.path)
    } else if (next) {
      router.replace(next.path)
    }
  } else {
    tabs.remove(path)
  }
}

function closeOthers(path: string) {
  tabs.removeOthers(path)
  router.replace(path)
}

function closeAll() {
  tabs.removeAll()
  const home = tabs.list[0]
  if (home) router.replace(home.path)
}

/** 可关闭的标签数量:用来决定"关闭其他 / 关闭所有"是否可用 */
const closableCount = computed(() => tabs.list.filter((t) => !t.affix).length)

/**
 * 右侧只留一个图标按钮,两个操作收进下拉菜单:
 * 文字按钮并排太占位置,也压不住这一行的视觉重心。
 */
const moreItems = computed<MenuProps['items']>(() => [
  { key: 'others', label: '关闭其他', icon: h(CloseCircleOutlined), disabled: closableCount.value <= 1 },
  { key: 'all', label: '关闭所有', icon: h(DeleteOutlined), disabled: closableCount.value === 0 },
])

function onMoreClick({ key }: { key: string | number }) {
  if (key === 'others') closeOthers(tabs.active)
  else if (key === 'all') closeAll()
}

const ctx = ref<{ path: string; x: number; y: number } | null>(null)
function onContext(path: string, e: MouseEvent) {
  e.preventDefault()
  ctx.value = { path, x: e.clientX, y: e.clientY }
}
function hideCtx() {
  ctx.value = null
}

onBeforeUnmount(() => hideCtx())

const visible = computed(() => tabs.list.length > 1 || (tabs.list[0] && !tabs.list[0].affix))
</script>

<template>
  <div v-if="visible" class="shi-tabs" @click="hideCtx">
    <div ref="scrollEl" class="shi-tabs__bar">
      <div
        v-for="t in tabs.list"
        :key="t.path"
        class="shi-tab"
        :class="{ 'is-active': t.path === tabs.active }"
        :title="t.title"
        @click="go(t.path)"
        @contextmenu="onContext(t.path, $event)"
      >
        <span class="shi-tab__label">{{ t.title }}</span>
        <span v-if="!t.affix" class="shi-tab__close" @click.stop="close(t.path, $event)">
          <CloseOutlined />
        </span>
      </div>
    </div>
    <div class="shi-tabs__actions">
      <Dropdown placement="bottomRight" trigger="click">
        <button type="button" class="shi-tabs__more" title="标签页操作" data-testid="tabs-more">
          <MoreOutlined />
        </button>
        <template #overlay>
          <Menu :items="moreItems" @click="onMoreClick" />
        </template>
      </Dropdown>
    </div>
    <ul
      v-if="ctx"
      class="shi-tabs__ctx"
      :style="{ top: ctx.y + 'px', left: ctx.x + 'px' }"
      @click.stop
    >
      <li class="is-disabled"><span>刷新</span></li>
      <li @click="close(ctx.path, $event); hideCtx()"><span>关闭</span></li>
      <li @click="closeOthers(ctx.path); hideCtx()"><span>关闭其他</span></li>
      <li @click="closeAll(); hideCtx()"><span>关闭所有</span></li>
    </ul>
  </div>
</template>

<style scoped>
/* 标签页条:一行白底,靠卡片化的圆角小块区分标签,不再用带边框的 Tag */
.shi-tabs {
  position: relative;
  display: flex;
  align-items: center;
  flex: 0 0 auto;
  height: 40px;
  padding: 0 8px;
  background: var(--shi-surface);
  border-bottom: 1px solid var(--shi-divider);
  user-select: none;
}
.shi-tabs__bar {
  flex: 1;
  display: flex;
  align-items: center;
  gap: 8px;
  height: 100%;
  overflow-x: auto;
  overflow-y: hidden;
  /* 横向滚动条会把这一行撑高,隐藏它,滚轮/触控板仍可横向滚动 */
  scrollbar-width: none;
}
.shi-tabs__bar::-webkit-scrollbar {
  display: none;
}

/* 单个标签:无边框的圆角小块,激活态用主题色淡底,层次全交给背景色 */
.shi-tab {
  position: relative;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  flex: 0 0 auto;
  height: 28px;
  padding: 0 10px;
  border-radius: var(--shi-radius);
  color: var(--shi-text-secondary);
  font-size: 13px;
  line-height: 1;
  white-space: nowrap;
  cursor: pointer;
  transition: background-color 0.18s ease, color 0.18s ease;
}
/* 标签之间的竖线:落在两个圆角块的空隙正中,不占标签内部空间(悬停底色不会盖住它) */
.shi-tab + .shi-tab::before {
  content: '';
  position: absolute;
  left: -4px;
  top: 50%;
  width: 1px;
  height: 12px;
  margin-top: -6px;
  background: var(--shi-divider-strong);
}
.shi-tab:hover {
  background: var(--shi-surface-hover);
  color: var(--shi-text);
}
.shi-tab.is-active {
  background: var(--shi-tint);
  color: var(--shi-primary);
  font-weight: 500;
}
.shi-tab__label {
  max-width: 160px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* 关闭按钮:平时不显示,悬停/激活时才出现,标签本身更安静 */
.shi-tab__close {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 16px;
  height: 16px;
  margin-right: -3px;
  border-radius: 50%;
  font-size: 10px;
  color: var(--shi-text-muted);
  opacity: 0;
  transition: opacity 0.15s ease, background-color 0.15s ease, color 0.15s ease;
}
.shi-tab:hover .shi-tab__close,
.shi-tab.is-active .shi-tab__close {
  opacity: 1;
}
.shi-tab__close:hover {
  background: color-mix(in srgb, var(--shi-text) 14%, transparent);
  color: var(--shi-text);
}

/* 右侧操作区:竖线分隔 + 一个图标按钮,点开是下拉菜单 */
.shi-tabs__actions {
  position: relative;
  display: flex;
  align-items: center;
  flex: 0 0 auto;
  margin-left: 6px;
  padding-left: 8px;
}
.shi-tabs__actions::before {
  content: '';
  position: absolute;
  left: 0;
  top: 50%;
  width: 1px;
  height: 16px;
  margin-top: -8px;
  background: var(--shi-divider);
}
.shi-tabs__more {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  padding: 0;
  border: none;
  border-radius: var(--shi-radius);
  background: transparent;
  color: var(--shi-text-secondary);
  font-size: 14px;
  cursor: pointer;
  transition: background-color 0.18s ease, color 0.18s ease;
}
.shi-tabs__more:hover {
  background: var(--shi-surface-hover);
  color: var(--shi-primary);
}
.shi-tabs__more:focus-visible {
  outline: 2px solid color-mix(in srgb, var(--shi-primary) 45%, transparent);
  outline-offset: 1px;
}

/* 右键菜单:与下拉菜单保持同一套视觉 */
.shi-tabs__ctx {
  position: fixed;
  z-index: 1100;
  margin: 0;
  padding: 4px;
  list-style: none;
  background: var(--shi-surface);
  border: 1px solid var(--shi-border);
  border-radius: var(--shi-radius-lg);
  box-shadow: var(--shi-shadow-md);
  font-size: 13px;
  min-width: 110px;
}
.shi-tabs__ctx li {
  padding: 6px 10px;
  border-radius: var(--shi-radius);
  cursor: pointer;
  color: var(--shi-text);
}
.shi-tabs__ctx li:hover {
  background: var(--shi-surface-hover);
  color: var(--shi-primary);
}
.shi-tabs__ctx li.is-disabled {
  color: var(--shi-text-muted);
  cursor: not-allowed;
}
.shi-tabs__ctx li.is-disabled:hover {
  background: transparent;
  color: var(--shi-text-muted);
}
</style>
