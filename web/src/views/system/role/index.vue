<script setup lang="ts">
import { api } from '@/api'
import type { DeptResp, MenuNodeResp, RoleResp } from '@/api'
import { Alert, Button, Drawer, Form, Input, InputNumber, Modal, Popconfirm, Select, Space, Switch, Table, Tag, Tree, message } from 'ant-design-vue'
import { ReloadOutlined } from '@ant-design/icons-vue'
import { computed, onMounted, reactive, ref } from 'vue'
import AuditHistoryDrawer from '@/components/AuditHistoryDrawer.vue'
import { DATA_SCOPE_LABELS } from '@/utils/format'
import TablePageLayout from '@/components/TablePageLayout.vue'
import { reportError } from '@/utils/report'
import { tablePagination } from '@/utils/table'


const rows = ref<RoleResp[]>([])
const total = ref(0)
const loading = ref(false)
const query = reactive({ keyword: '', page: 1, size: 10 })

const columns = [
  { title: '编码', dataIndex: 'code', key: 'code' },
  { title: '名称', dataIndex: 'name', key: 'name' },
  { title: '类型', key: 'type', width: 90 },
  { title: '数据范围', key: 'dataScope', width: 140 },
  { title: '状态', key: 'status', width: 90 },
  { title: '排序', dataIndex: 'sort', key: 'sort', width: 80 },
  { title: '操作', key: 'action', width: 290 },
]

async function load() {
  loading.value = true
  try {
    const result = await api.roles.page({ keyword: query.keyword.trim(), page: query.page, size: query.size })
    rows.value = result.records
    total.value = result.total
  } catch (error) {
    reportError(error)
  } finally {
    loading.value = false
  }
}

/** 清空搜索条件并回到第一页 */
function reset() {
  query.keyword = ''
  search()
}

function search() {
  query.page = 1
  void load()
}

function onTableChange(pagination: { current?: number; pageSize?: number }) {
  query.page = pagination.current ?? 1
  query.size = pagination.pageSize ?? query.size
  void load()
}

// ---------------------------------------------------------------- 新增 / 编辑

const editing = ref<RoleResp | null>(null)
const editOpen = ref(false)
const saving = ref(false)
const form = reactive({ code: '', name: '', sort: 0, status: 0, remark: '' })

function openCreate() {
  editing.value = null
  Object.assign(form, { code: '', name: '', sort: 0, status: 0, remark: '' })
  editOpen.value = true
}

function openEdit(role: RoleResp) {
  editing.value = role
  Object.assign(form, { code: role.code, name: role.name, sort: role.sort, status: role.status, remark: role.remark ?? '' })
  editOpen.value = true
}

async function save() {
  if (!form.name.trim() || (!editing.value && !form.code.trim())) {
    message.warning('请填写编码和名称')
    return
  }
  saving.value = true
  try {
    if (editing.value) {
      await api.roles.update(editing.value.id, {
        name: form.name.trim(), sort: form.sort, remark: form.remark.trim(),
        // 内置角色不能停用,不提交状态
        ...(editing.value.type === 1 ? {} : { status: form.status }),
      })
    } else {
      await api.roles.create({ code: form.code.trim(), name: form.name.trim(), sort: form.sort, remark: form.remark.trim() || undefined })
    }
    editOpen.value = false
    message.success('已保存')
    await load()
  } catch (error) {
    reportError(error)
  } finally {
    saving.value = false
  }
}

async function remove(role: RoleResp) {
  try {
    await api.roles.remove(role.id)
    message.success('已删除')
    await load()
  } catch (error) {
    reportError(error)
  }
}

// ---------------------------------------------------------------- 授权

const history = ref<RoleResp | null>(null)
const grantRole = ref<RoleResp | null>(null)
const grantLoading = ref(false)
const grantSaving = ref(false)
const menus = ref<MenuNodeResp[]>([])
const depts = ref<DeptResp[]>([])
const checked = ref<string[]>([])
const dataScope = ref(4)
const deptIds = ref<string[]>([])
/** 树的数据是异步加载的,default-expand-all 只在首次挂载时生效,所以显式维护展开状态。 */
const expanded = ref<string[]>([])

const readonly = computed(() => grantRole.value?.type === 1)
const menuById = computed(() => new Map(menus.value.map((m) => [m.id, m])))

interface TreeNode {
  key: string
  title: string
  children: TreeNode[]
}

/** 平铺的菜单按 parentId 组树;父节点不在可授权范围内(被过滤掉)的当作根。 */
const treeData = computed<TreeNode[]>(() => {
  const nodes = new Map<string, TreeNode>(
    menus.value.map((m) => [m.id, { key: m.id, title: m.permission ? `${m.name}(${m.permission})` : m.name, children: [] }]),
  )
  const roots: TreeNode[] = []
  for (const m of menus.value) {
    const node = nodes.get(m.id)!
    const parent = nodes.get(m.parentId)
    if (parent) parent.children.push(node)
    else roots.push(node)
  }
  return roots
})

function ancestorsOf(id: string): string[] {
  const result: string[] = []
  for (let m = menuById.value.get(id); m; m = menuById.value.get(m.parentId)) {
    if (m.id !== id) result.push(m.id)
    if (result.length > 10) break
  }
  return result
}

function descendantsOf(id: string): string[] {
  const result: string[] = []
  const walk = (parent: string) => {
    for (const m of menus.value) {
      if (m.parentId === parent) {
        result.push(m.id)
        walk(m.id)
      }
    }
  }
  walk(id)
  return result
}

/**
 * 勾选按钮时自动勾选它所在的菜单(没有菜单入口,按钮权限没有意义);取消勾选菜单时一并取消其下按钮。
 * 服务端不做这种隐式补全——授予的权限始终是明确选中的那些。
 */
function onCheck(keys: { checked: (string | number)[] } | (string | number)[], info: { node: { key: string | number }; checked: boolean }) {
  if (readonly.value) return
  const current = new Set((Array.isArray(keys) ? keys : keys.checked).map(String))
  const key = String(info.node.key)
  if (info.checked) {
    ancestorsOf(key).forEach((a) => current.add(a))
  } else {
    descendantsOf(key).forEach((d) => current.delete(d))
  }
  checked.value = [...current]
}

const deptOptions = computed(() => depts.value.map((d) => ({ value: d.id, label: d.name })))

async function openGrant(role: RoleResp) {
  grantRole.value = role
  grantLoading.value = true
  try {
    const [detail, assignable, deptList] = await Promise.all([
      api.roles.get(role.id),
      api.roles.assignableMenus(),
      api.depts.list().catch(() => [] as DeptResp[]),
    ])
    menus.value = assignable
    expanded.value = assignable.filter((m) => assignable.some((c) => c.parentId === m.id)).map((m) => m.id)
    depts.value = deptList
    checked.value = detail.menuIds
    dataScope.value = detail.role.dataScope
    deptIds.value = detail.deptIds
  } catch (error) {
    reportError(error)
    grantRole.value = null
  } finally {
    grantLoading.value = false
  }
}

async function saveGrant() {
  const role = grantRole.value
  if (!role || readonly.value) return
  if (dataScope.value === 5 && deptIds.value.length === 0) {
    message.warning('自定义数据范围需要选择部门')
    return
  }
  grantSaving.value = true
  try {
    // 先菜单后数据范围;任何一步被拒绝(例如超出自己的权限)都会明确提示
    await api.roles.assignMenus(role.id, checked.value)
    await api.roles.assignDataScope(role.id, dataScope.value, dataScope.value === 5 ? deptIds.value : [])
    message.success('授权已保存,拥有该角色的在线用户下次操作即生效')
    grantRole.value = null
    await load()
  } catch (error) {
    reportError(error)
  } finally {
    grantSaving.value = false
  }
}

onMounted(load)
</script>

<template>
  <TablePageLayout>
    <template #search>
      <Form :model="query" layout="inline" @finish="search">
        <Form.Item label="关键字">
          <Input v-model:value="query.keyword" placeholder="编码 / 名称" allow-clear :maxlength="64" />
        </Form.Item>
        <Form.Item>
          <Space :size="8">
            <Button type="primary" html-type="submit" data-testid="role-search">查询</Button>
            <Button @click="reset">重置</Button>
          </Space>
        </Form.Item>
      </Form>
    </template>

    <template #actions>
      <Button v-permission="'system:role:create'" type="primary" data-testid="role-create" @click="openCreate">新增角色</Button>
    </template>

    <template #extra>
      <Button type="text" title="刷新" :loading="loading" @click="load">
        <template #icon><ReloadOutlined /></template>
      </Button>
    </template>

    <Table
      :columns="columns"
      :data-source="rows"
      :loading="loading"
      row-key="id"
      size="middle"
      :pagination="tablePagination(query, total)"
      @change="onTableChange"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'type'">
          <Tag :color="record.type === 1 ? 'purple' : 'default'">{{ record.type === 1 ? '内置' : '自定义' }}</Tag>
        </template>
        <template v-else-if="column.key === 'dataScope'">{{ DATA_SCOPE_LABELS[record.dataScope] ?? record.dataScope }}</template>
        <template v-else-if="column.key === 'status'">
          <Tag :color="record.status === 0 ? 'success' : 'default'">{{ record.status === 0 ? '启用' : '停用' }}</Tag>
        </template>
        <template v-else-if="column.key === 'action'">
          <Space :size="8">
            <a v-permission="'system:role:update'" @click="openEdit(record as RoleResp)">编辑</a>
            <a v-permission="'system:role:assign-menu'" data-testid="role-grant" @click="openGrant(record as RoleResp)">授权</a>
            <a v-permission="'audit:history:view'" data-testid="role-history" @click="history = record as RoleResp">变更历史</a>
            <Popconfirm v-if="record.type !== 1" title="确认删除该角色?" @confirm="remove(record as RoleResp)">
              <a v-permission="'system:role:delete'" class="shi-danger">删除</a>
            </Popconfirm>
          </Space>
        </template>
      </template>
    </Table>
  </TablePageLayout>

  <Modal v-model:open="editOpen" :title="editing ? '编辑角色' : '新增角色'" :confirm-loading="saving" @ok="save">
    <Form :model="form" layout="vertical">
      <Form.Item label="编码" required extra="创建后不可修改;新角色默认没有任何菜单,数据范围为仅本人">
        <Input v-model:value="form.code" :disabled="!!editing" placeholder="编码" :maxlength="64" />
      </Form.Item>
      <Form.Item label="名称" required><Input v-model:value="form.name" placeholder="名称" :maxlength="64" /></Form.Item>
      <Form.Item label="排序"><InputNumber v-model:value="form.sort" :min="0" :max="9999" /></Form.Item>
      <Form.Item v-if="editing && editing.type !== 1" label="启用">
        <Switch :checked="form.status === 0" @change="(v: boolean | string | number) => (form.status = v ? 0 : 1)" />
      </Form.Item>
      <Form.Item label="备注"><Input v-model:value="form.remark" placeholder="备注" :maxlength="255" /></Form.Item>
    </Form>
  </Modal>

  <Drawer :open="!!grantRole" :title="`授权:${grantRole?.name ?? ''}`" :width="520" @close="grantRole = null">
    <Alert
      v-if="readonly"
      type="info"
      show-icon
      message="内置角色的授权由平台维护,不能修改"
      style="margin-bottom: 16px"
    />
    <Alert
      v-else
      type="info"
      show-icon
      message="只能授予租户套餐范围内、且你自己拥有的权限"
      style="margin-bottom: 16px"
    />

    <h4>菜单与按钮权限</h4>
    <Tree
      checkable
      check-strictly
      v-model:expanded-keys="expanded"
      :disabled="readonly"
      :tree-data="treeData"
      :checked-keys="checked"
      :selectable="false"
      data-testid="grant-tree"
      @check="onCheck"
    />

    <h4 style="margin-top: 20px">数据范围</h4>
    <Select
      v-model:value="dataScope"
      :disabled="readonly"
      style="width: 100%"
      :options="Object.entries(DATA_SCOPE_LABELS).map(([value, label]) => ({ value: Number(value), label }))"
    />
    <Select
      v-if="dataScope === 5"
      v-model:value="deptIds"
      :disabled="readonly"
      mode="multiple"
      :options="deptOptions"
      placeholder="选择部门(只能选你自己可见的部门)"
      style="width: 100%; margin-top: 8px"
    />

    <template #footer>
      <Space>
        <Button @click="grantRole = null">取消</Button>
        <Button v-if="!readonly" type="primary" :loading="grantSaving || grantLoading" data-testid="grant-save" @click="saveGrant">保存</Button>
      </Space>
    </template>
  </Drawer>

  <AuditHistoryDrawer
    :open="!!history"
    biz-type="role"
    :biz-id="history?.id ?? ''"
    :title="`变更历史:${history?.name ?? ''}`"
    @update:open="history = null"
  />
</template>

<style scoped>
.shi-danger {
  color: #ff4d4f;
}
</style>
