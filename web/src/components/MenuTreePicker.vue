<script setup lang="ts">
import type { MenuNodeResp } from '@/api'
import { Tree } from 'ant-design-vue'
import { computed, ref, watch } from 'vue'

/**
 * 菜单/按钮勾选树。勾选按钮时自动勾选它所在的菜单和目录(没有菜单入口,按钮权限没有意义);
 * 取消勾选菜单时一并取消其下的按钮。服务端不做这种隐式补全——提交的始终是明确选中的那些。
 */
const props = defineProps<{ menus: MenuNodeResp[]; modelValue: string[]; disabled?: boolean }>()
const emit = defineEmits<{ 'update:modelValue': [value: string[]] }>()

interface TreeNode {
  key: string
  title: string
  children: TreeNode[]
}

const byId = computed(() => new Map(props.menus.map((m) => [m.id, m])))
/** 树的数据是异步加载的,default-expand-all 只在首次挂载时生效,所以显式维护展开状态。 */
const expanded = ref<string[]>([])
watch(
  () => props.menus,
  (menus) => {
    expanded.value = menus.filter((m) => menus.some((c) => c.parentId === m.id)).map((m) => m.id)
  },
  { immediate: true },
)

const treeData = computed<TreeNode[]>(() => {
  const nodes = new Map<string, TreeNode>(
    props.menus.map((m) => [m.id, { key: m.id, title: m.permission ? `${m.name}(${m.permission})` : m.name, children: [] }]),
  )
  const roots: TreeNode[] = []
  for (const m of props.menus) {
    const node = nodes.get(m.id)!
    const parent = nodes.get(m.parentId)
    if (parent) parent.children.push(node)
    else roots.push(node)
  }
  return roots
})

function ancestorsOf(id: string): string[] {
  const result: string[] = []
  for (let m = byId.value.get(id); m; m = byId.value.get(m.parentId)) {
    if (m.id !== id) result.push(m.id)
    if (result.length > 10) break
  }
  return result
}

function descendantsOf(id: string): string[] {
  const result: string[] = []
  const walk = (parent: string) => {
    for (const m of props.menus) {
      if (m.parentId === parent) {
        result.push(m.id)
        walk(m.id)
      }
    }
  }
  walk(id)
  return result
}

function onCheck(keys: { checked: (string | number)[] } | (string | number)[], info: { node: { key: string | number }; checked: boolean }) {
  if (props.disabled) return
  const current = new Set((Array.isArray(keys) ? keys : keys.checked).map(String))
  const key = String(info.node.key)
  if (info.checked) {
    ancestorsOf(key).forEach((a) => current.add(a))
  } else {
    descendantsOf(key).forEach((d) => current.delete(d))
  }
  emit('update:modelValue', [...current])
}
</script>

<template>
  <Tree
    checkable
    check-strictly
    v-model:expanded-keys="expanded"
    :disabled="disabled"
    :tree-data="treeData"
    :checked-keys="modelValue"
    :selectable="false"
    data-testid="menu-tree"
    @check="onCheck"
  />
</template>
