<script setup lang="ts">
import { computed, h, ref, watch } from 'vue'
import { RouterLink, RouterView, useRoute, useRouter } from 'vue-router'
import { Button, Layout, Menu, Space } from 'ant-design-vue'
import type { MenuProps } from 'ant-design-vue'
import type { NavMenu } from '@/api'
import { APP_TITLE } from '@/config'
import { isRoutableMenu } from '@/router/menu-routes'
import { useAppStore } from '@/stores/app'
import { useAuthStore } from '@/stores/auth'

const { Sider, Header, Content } = Layout

const title = APP_TITLE
const route = useRoute()
const router = useRouter()
const app = useAppStore()
const auth = useAuthStore()

type ItemType = NonNullable<MenuProps['items']>[number]

interface NavEntry {
  key: string
  label: string
  /** 目录没有路径 */
  path?: string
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
        entries.push({ key: `m${node.id}`, label: node.name, path: node.path })
      }
    } else {
      const children = toEntries(node.children)
      if (children.length > 0) {
        entries.push({ key: `m${node.id}`, label: node.name, children })
      }
    }
  }
  return entries
}

const entries = computed<NavEntry[]>(() => [
  { key: 'dashboard', label: '概览', path: '/dashboard' },
  ...toEntries(auth.me?.menus ?? []),
])

function toItems(list: NavEntry[]): ItemType[] {
  return list.map((entry) =>
    entry.children
      ? { key: entry.key, label: entry.label, children: toItems(entry.children) }
      : { key: entry.key, label: h(RouterLink, { to: entry.path! }, () => entry.label) },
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

async function logout() {
  await auth.logout()
  await router.replace('/login')
}
</script>

<template>
  <Layout class="shi-layout">
    <Sider v-model:collapsed="app.collapsed" collapsible theme="dark" :width="220">
      <div class="shi-logo">{{ title }}</div>
      <Menu
        v-model:open-keys="openKeys"
        theme="dark"
        mode="inline"
        :selected-keys="selectedKeys"
        :items="items"
        data-testid="side-menu"
      />
    </Sider>
    <Layout>
      <Header class="shi-header">
        <span>{{ route.meta.title ?? '' }}</span>
        <Space v-if="auth.me" data-testid="user-area">
          <span data-testid="user-name">{{ auth.me.nickname }}({{ auth.me.tenantName ?? auth.me.tenantCode }})</span>
          <RouterLink to="/change-password">修改密码</RouterLink>
          <Button type="link" data-testid="logout" @click="logout">退出登录</Button>
        </Space>
      </Header>
      <Content class="shi-content">
        <RouterView />
      </Content>
    </Layout>
  </Layout>
</template>

<style scoped>
.shi-layout {
  min-height: 100vh;
}
.shi-logo {
  height: 48px;
  line-height: 48px;
  padding: 0 16px;
  color: #fff;
  font-weight: 600;
  white-space: nowrap;
  overflow: hidden;
}
.shi-header {
  background: #fff;
  padding: 0 24px;
  font-size: 16px;
  font-weight: 500;
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.shi-content {
  margin: 16px;
  padding: 24px;
  background: #fff;
  min-height: 280px;
}
</style>
