<script setup lang="ts">
import { api } from '@/api'
import type { DeptResp } from '@/api'
import { Button, Form, Input, InputNumber, Modal, Popconfirm, Select, Space, Table, Tag, message } from 'ant-design-vue'
import { ReloadOutlined } from '@ant-design/icons-vue'
import { computed, onMounted, reactive, ref, watch } from 'vue'
import TablePageLayout from '@/components/TablePageLayout.vue'
import { reportError } from '@/utils/report'

interface DeptRow extends DeptResp {
  children?: DeptRow[]
}

const all = ref<DeptResp[]>([])
const loading = ref(false)

// 搜索条件:输入框绑定 query,点「查询」才把条件落到 applied 上,和全站列表页一致
const query = reactive<{ parentId?: string; keyword: string }>({ parentId: undefined, keyword: '' })
const applied = reactive<{ parentId?: string; keyword: string }>({ parentId: undefined, keyword: '' })

const columns = [
  { title: '名称', dataIndex: 'name', key: 'name' },
  { title: '排序', dataIndex: 'sort', key: 'sort', width: 90 },
  { title: '状态', key: 'status', width: 90 },
  { title: '操作', key: 'action', width: 170 },
]

/** 部门下拉:按层级缩进,用于搜索条件和新增弹窗的「上级部门」。 */
const deptOptions = computed(() => {
  const byId = new Map(all.value.map((d) => [d.id, d]))
  const depth = (d: DeptResp): number => {
    let level = 0
    for (let p = byId.get(d.parentId); p && level < 10; p = byId.get(p.parentId)) level += 1
    return level
  }
  return [...all.value]
    .sort((a, b) => a.sort - b.sort || a.name.localeCompare(b.name, 'zh-CN'))
    .map((d) => ({ value: d.id, label: `${'　'.repeat(depth(d))}${d.name}` }))
})

/** parentId 不在当前数据范围内的,当作根节点,避免整棵子树凭空消失。 */
function buildTree(list: DeptResp[]): DeptRow[] {
  const ids = new Set(list.map((d) => d.id))
  const childrenOf = new Map<string, DeptResp[]>()
  const roots: DeptResp[] = []
  for (const d of list) {
    if (d.parentId !== '0' && ids.has(d.parentId)) {
      const siblings = childrenOf.get(d.parentId)
      if (siblings) siblings.push(d)
      else childrenOf.set(d.parentId, [d])
    } else {
      roots.push(d)
    }
  }
  const byOrder = (a: DeptResp, b: DeptResp) => a.sort - b.sort || a.name.localeCompare(b.name, 'zh-CN')
  const toNode = (d: DeptResp): DeptRow => {
    const kids = (childrenOf.get(d.id) ?? []).slice().sort(byOrder)
    return kids.length ? { ...d, children: kids.map(toNode) } : { ...d }
  }
  return roots.slice().sort(byOrder).map(toNode)
}

/** 按条件过滤:上级部门限制在该子树内;名称命中时保留祖先,保证树结构完整。 */
const filtered = computed<DeptResp[]>(() => {
  let list = all.value
  if (applied.parentId) {
    const descendants = new Set<string>([applied.parentId])
    let grew = true
    while (grew) {
      grew = false
      for (const d of list) {
        if (descendants.has(d.parentId) && !descendants.has(d.id)) {
          descendants.add(d.id)
          grew = true
        }
      }
    }
    list = list.filter((d) => descendants.has(d.id))
  }
  const keyword = applied.keyword.trim()
  if (!keyword) return list
  const byId = new Map(list.map((d) => [d.id, d]))
  const keep = new Set<string>()
  for (const d of list) {
    if (!d.name.includes(keyword)) continue
    // 命中节点连同祖先一起保留,祖先只是作为结构展示
    for (let node: DeptResp | undefined = d; node; node = byId.get(node.parentId)) {
      if (keep.has(node.id)) break
      keep.add(node.id)
    }
  }
  return list.filter((d) => keep.has(d.id))
})

const tree = computed<DeptRow[]>(() => buildTree(filtered.value))

/** 数据异步到达,default-expand-all-rows 只在首次渲染生效,所以显式维护展开状态。 */
const expanded = ref<string[]>([])
const collect = (nodes: DeptRow[]): string[] =>
  nodes.flatMap((n) => (n.children?.length ? [n.id, ...collect(n.children)] : []))
watch(tree, (nodes) => (expanded.value = collect(nodes)), { immediate: true })

async function load() {
  loading.value = true
  try {
    all.value = await api.depts.list()
  } catch (error) {
    reportError(error)
  } finally {
    loading.value = false
  }
}

function search() {
  applied.parentId = query.parentId
  applied.keyword = query.keyword
}

function reset() {
  query.parentId = undefined
  query.keyword = ''
  search()
}

// ---------------------------------------------------------------- 新增

const createOpen = ref(false)
const saving = ref(false)
/** 从哪一行点进来的:只用于弹窗标题,parentId 已经写进表单。 */
const createUnder = ref<DeptResp | null>(null)
const form = reactive<{ parentId: string; name: string; sort: number }>({ parentId: '0', name: '', sort: 0 })

function openCreate(under?: DeptResp | null) {
  createUnder.value = under ?? null
  Object.assign(form, { parentId: under?.id ?? '0', name: '', sort: 0 })
  createOpen.value = true
}

async function save() {
  if (!form.name.trim()) {
    message.warning('请输入部门名称')
    return
  }
  saving.value = true
  try {
    await api.depts.create({ parentId: form.parentId, name: form.name.trim(), sort: form.sort })
    message.success(createUnder.value ? `已在「${createUnder.value.name}」下新增` : '已新增')
    createOpen.value = false
    await load()
  } catch (error) {
    reportError(error)
  } finally {
    saving.value = false
  }
}

async function remove(dept: DeptResp) {
  try {
    await api.depts.remove(dept.id)
    message.success('已删除')
    await load()
  } catch (error) {
    reportError(error)
  }
}

onMounted(load)
</script>

<template>
  <TablePageLayout>
    <template #search>
      <Form :model="query" layout="inline" @finish="search">
        <Form.Item label="上级部门">
          <Select
            v-model:value="query.parentId"
            :options="deptOptions"
            placeholder="全部"
            allow-clear
            style="width: 220px"
          />
        </Form.Item>
        <Form.Item label="名称">
          <Input v-model:value="query.keyword" placeholder="部门名称" allow-clear :maxlength="64" />
        </Form.Item>
        <Form.Item>
          <Space :size="8">
            <Button type="primary" html-type="submit" data-testid="dept-search">查询</Button>
            <Button @click="reset">重置</Button>
          </Space>
        </Form.Item>
      </Form>
    </template>

    <template #actions>
      <Button v-permission="'system:dept:create'" type="primary" data-testid="dept-create" @click="openCreate(null)">新增部门</Button>
    </template>

    <template #extra>
      <Button type="text" title="刷新" :loading="loading" @click="load">
        <template #icon><ReloadOutlined /></template>
      </Button>
    </template>

    <Table
      :columns="columns"
      :data-source="tree"
      :loading="loading"
      row-key="id"
      size="middle"
      :pagination="false"
      v-model:expanded-row-keys="expanded"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'status'">
          <Tag :color="record.status === 0 ? 'success' : 'default'">{{ record.status === 0 ? '启用' : '停用' }}</Tag>
        </template>
        <template v-else-if="column.key === 'action'">
          <Space :size="8">
            <a v-permission="'system:dept:create'" data-testid="dept-add-child" @click="openCreate(record as DeptResp)">新增子级</a>
            <Popconfirm title="确认删除该部门?" @confirm="remove(record as DeptResp)">
              <a v-permission="'system:dept:delete'" class="shi-danger" data-testid="dept-delete">删除</a>
            </Popconfirm>
          </Space>
        </template>
      </template>
    </Table>
  </TablePageLayout>

  <Modal
    v-model:open="createOpen"
    :title="createUnder ? `在「${createUnder.name}」下新增子级` : '新增部门'"
    :confirm-loading="saving"
    destroy-on-close
    @ok="save"
  >
    <Form :model="form" layout="vertical">
      <Form.Item label="上级部门" required>
        <Select v-model:value="form.parentId" :options="[{ value: '0', label: '顶级部门' }, ...deptOptions]" />
      </Form.Item>
      <Form.Item label="部门名称" required>
        <Input v-model:value="form.name" :maxlength="64" placeholder="例如:研发部" @press-enter="save" />
      </Form.Item>
      <Form.Item label="排序" extra="数字越小越靠前">
        <InputNumber v-model:value="form.sort" :min="0" :max="9999" />
      </Form.Item>
    </Form>
  </Modal>
</template>

<style scoped>
.shi-danger {
  color: #ff4d4f;
}
</style>
