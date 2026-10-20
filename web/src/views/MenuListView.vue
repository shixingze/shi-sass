<script setup lang="ts">
import { api } from '@/api'
import type { MenuResp } from '@/api'
import { Alert, Button, Form, Input, InputNumber, Modal, Popconfirm, Select, Space, Switch, Table, Tag, message } from 'ant-design-vue'
import { computed, onMounted, reactive, ref } from 'vue'
import AuditHistoryDrawer from '@/components/AuditHistoryDrawer.vue'
import { MENU_TYPE_LABELS } from '@/utils/format'
import { reportError } from '@/utils/report'

interface MenuRow extends MenuResp {
  children?: MenuRow[]
}

const all = ref<MenuResp[]>([])
const loading = ref(false)
/** 数据是异步加载的,default-expand-all-rows 只在首次渲染时生效,所以显式维护展开状态。 */
const expanded = ref<string[]>([])

const columns = [
  { title: '名称', dataIndex: 'name', key: 'name' },
  { title: '类型', key: 'type', width: 80 },
  { title: '权限标识', dataIndex: 'permission', key: 'permission' },
  { title: '路由', dataIndex: 'path', key: 'path' },
  { title: '排序', dataIndex: 'sort', key: 'sort', width: 70 },
  { title: '状态', key: 'status', width: 90 },
  { title: '操作', key: 'action', width: 230 },
]

/** 平铺的菜单按 parentId 组树;父节点不存在的当作根。 */
const tree = computed<MenuRow[]>(() => {
  const nodes = new Map<string, MenuRow>(all.value.map((m) => [m.id, { ...m }]))
  const roots: MenuRow[] = []
  for (const m of all.value) {
    const node = nodes.get(m.id)!
    const parent = nodes.get(m.parentId)
    if (parent) (parent.children ??= []).push(node)
    else roots.push(node)
  }
  return roots
})

async function load() {
  loading.value = true
  try {
    all.value = await api.menus.list()
    expanded.value = all.value.filter((m) => all.value.some((c) => c.parentId === m.id)).map((m) => m.id)
  } catch (error) {
    reportError(error)
  } finally {
    loading.value = false
  }
}

// ---------------------------------------------------------------- 新增 / 编辑

const editing = ref<MenuResp | null>(null)
const parent = ref<MenuResp | null>(null)
const editOpen = ref(false)
const saving = ref(false)
const form = reactive({
  type: 1, name: '', permission: '', path: '', component: '', icon: '', sort: 0, visible: 1, keepAlive: 1, status: 0,
})

/** 父节点类型决定可以新增什么:根下是目录/菜单,目录下是目录/菜单,菜单下只能是按钮。 */
const typeOptions = computed(() => {
  const allowed = parent.value ? (parent.value.type === 2 ? [3] : [1, 2]) : [1, 2]
  return allowed.map((value) => ({ value, label: MENU_TYPE_LABELS[value] }))
})

function openCreate(under: MenuResp | null) {
  editing.value = null
  parent.value = under
  Object.assign(form, {
    type: under?.type === 2 ? 3 : 2, name: '', permission: '', path: '', component: '', icon: '', sort: 0, visible: 1, keepAlive: 1, status: 0,
  })
  editOpen.value = true
}

function openEdit(menu: MenuResp) {
  editing.value = menu
  parent.value = null
  Object.assign(form, {
    type: menu.type, name: menu.name, permission: menu.permission ?? '', path: menu.path ?? '', component: menu.component ?? '',
    icon: menu.icon ?? '', sort: menu.sort, visible: menu.visible, keepAlive: menu.keepAlive, status: menu.status,
  })
  editOpen.value = true
}

async function save() {
  const isButton = form.type === 3
  if (!form.name.trim() || (form.type !== 1 && !form.permission.trim() && !editing.value) || (!isButton && !form.path.trim())) {
    message.warning(isButton ? '请填写名称和权限标识' : '请填写名称、路由路径(菜单还需要权限标识)')
    return
  }
  saving.value = true
  try {
    if (editing.value) {
      await api.menus.update(editing.value.id, {
        name: form.name.trim(),
        sort: form.sort,
        status: form.status,
        ...(isButton ? {} : {
          path: form.path.trim() || undefined,
          component: form.component.trim() || undefined,
          icon: form.icon.trim() || undefined,
          visible: form.visible,
          keepAlive: form.keepAlive,
        }),
      })
      message.success('已保存,停用/启用会让所有在线用户立即重载权限')
    } else {
      await api.menus.create({
        parentId: parent.value?.id ?? '0',
        name: form.name.trim(),
        type: form.type,
        permission: form.type === 1 ? undefined : form.permission.trim(),
        path: isButton ? undefined : form.path.trim(),
        component: isButton ? undefined : form.component.trim() || undefined,
        icon: form.icon.trim() || undefined,
        sort: form.sort,
        visible: form.visible,
        keepAlive: form.keepAlive,
      })
      message.success('已创建,已加入平台内置套餐;普通租户需要在套餐里勾选后才可使用')
    }
    editOpen.value = false
    await load()
  } catch (error) {
    reportError(error)
  } finally {
    saving.value = false
  }
}

async function remove(menu: MenuResp) {
  try {
    await api.menus.remove(menu.id)
    message.success('已删除,所有套餐和角色里的该权限已一并清理')
    await load()
  } catch (error) {
    reportError(error)
  }
}

const history = ref<MenuResp | null>(null)

onMounted(load)
</script>

<template>
  <Space class="shi-toolbar">
    <Button v-permission="'system:menu:create'" type="primary" data-testid="menu-create" @click="openCreate(null)">新增根节点</Button>
    <Button @click="load">刷新</Button>
  </Space>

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
      <template v-if="column.key === 'type'">
        <Tag :color="record.type === 1 ? 'blue' : record.type === 2 ? 'green' : 'default'">{{ MENU_TYPE_LABELS[record.type] }}</Tag>
      </template>
      <template v-else-if="column.key === 'status'">
        <Tag :color="record.status === 0 ? 'success' : 'default'">{{ record.status === 0 ? '启用' : '停用' }}</Tag>
      </template>
      <template v-else-if="column.key === 'action'">
        <Space :size="8">
          <a v-if="record.type !== 3" v-permission="'system:menu:create'" data-testid="menu-add-child" @click="openCreate(record as MenuResp)">新增子级</a>
          <a v-permission="'system:menu:update'" data-testid="menu-edit" @click="openEdit(record as MenuResp)">编辑</a>
          <a v-permission="'audit:history:view'" @click="history = record as MenuResp">变更历史</a>
          <Popconfirm v-if="!record.seed" title="确认删除该菜单?所有套餐和角色里的该权限会一并清理" @confirm="remove(record as MenuResp)">
            <a v-permission="'system:menu:delete'" class="shi-danger" data-testid="menu-delete">删除</a>
          </Popconfirm>
        </Space>
      </template>
    </template>
  </Table>

  <Modal
    v-model:open="editOpen"
    :title="editing ? `编辑:${editing.name}` : parent ? `在「${parent.name}」下新增` : '新增根节点'"
    :confirm-loading="saving"
    @ok="save"
  >
    <Alert
      v-if="editing"
      type="info"
      show-icon
      message="权限标识、类型、上级创建后不能修改(代码和已有授权都在引用它们);需要变更请删除后重建"
      style="margin-bottom: 16px"
    />
    <Form :model="form" layout="vertical">
      <Form.Item label="类型" required>
        <Select v-model:value="form.type" :disabled="!!editing" :options="typeOptions" />
      </Form.Item>
      <Form.Item label="名称" required><Input v-model:value="form.name" :maxlength="64" /></Form.Item>
      <Form.Item v-if="form.type !== 1" label="权限标识" :required="!editing" extra="形如 system:user:list,全局唯一">
        <Input v-model:value="form.permission" :disabled="!!editing" :maxlength="128" placeholder="module:resource:action" />
      </Form.Item>
      <template v-if="form.type !== 3">
        <Form.Item label="路由路径" required><Input v-model:value="form.path" :maxlength="200" placeholder="/system/user" /></Form.Item>
        <Form.Item v-if="form.type === 2" label="组件路径"><Input v-model:value="form.component" :maxlength="255" placeholder="system/user/index" /></Form.Item>
        <Form.Item label="图标"><Input v-model:value="form.icon" :maxlength="100" /></Form.Item>
      </template>
      <Form.Item label="排序"><InputNumber v-model:value="form.sort" :min="0" :max="9999" /></Form.Item>
      <Space v-if="form.type !== 3" :size="24">
        <Form.Item label="显示在侧栏">
          <Switch :checked="form.visible === 1" @change="(v: boolean | string | number) => (form.visible = v ? 1 : 0)" />
        </Form.Item>
        <Form.Item label="缓存页面">
          <Switch :checked="form.keepAlive === 1" @change="(v: boolean | string | number) => (form.keepAlive = v ? 1 : 0)" />
        </Form.Item>
      </Space>
      <Form.Item v-if="editing" label="启用" extra="停用后,拥有它的所有在线用户立即失去对应权限">
        <Switch :checked="form.status === 0" @change="(v: boolean | string | number) => (form.status = v ? 0 : 1)" />
      </Form.Item>
    </Form>
  </Modal>

  <AuditHistoryDrawer
    :open="!!history"
    biz-type="menu"
    :biz-id="history?.id ?? ''"
    :title="`变更历史:${history?.name ?? ''}`"
    @update:open="history = null"
  />
</template>

<style scoped>
.shi-toolbar {
  margin-bottom: 16px;
}
.shi-danger {
  color: #ff4d4f;
}
</style>
