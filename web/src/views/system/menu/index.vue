<script setup lang="ts">
import { api } from '@/api'
import type { MenuResp } from '@/api'
import {
  Alert, Button, Col, Form, Input, InputNumber, Modal, Popconfirm, Radio, Row, Select, Space, Switch, Table, Tag, message,
} from 'ant-design-vue'
import { ReloadOutlined } from '@ant-design/icons-vue'
import { computed, onMounted, reactive, ref } from 'vue'
import AuditHistoryDrawer from '@/components/AuditHistoryDrawer.vue'
import IconPicker from '@/components/IconPicker.vue'
import { hasView } from '@/router/components'
import { MENU_TYPE_LABELS } from '@/utils/format'
import TablePageLayout from '@/components/TablePageLayout.vue'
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

const byId = computed(() => new Map(all.value.map((m) => [m.id, m])))

/** 下拉里的层级缩进。 */
const depthOf = (menu: MenuResp): number => {
  let level = 0
  for (let p = byId.value.get(menu.parentId); p && level < 10; p = byId.value.get(p.parentId)) level += 1
  return level
}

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
const editOpen = ref(false)
const saving = ref(false)
const form = reactive<{
  parentId?: string; type: number; name: string; permission: string; path: string; component: string; icon: string;
  sort: number; visible: number; keepAlive: number; status: number;
}>({
  parentId: '0', type: 2, name: '', permission: '', path: '', component: '', icon: '',
  sort: 0, visible: 1, keepAlive: 1, status: 0,
})

const isButton = computed(() => form.type === 3)
const isDirectory = computed(() => form.type === 1)

/** 填了组件路径但前端没有对应文件:提前告诉管理员,否则保存后菜单会"建好了却看不见"。 */
const componentMissing = computed(() => form.type === 2 && !!form.component.trim() && !hasView(form.component))

/** 三种类型平铺成按钮组(目录 / 菜单 / 按钮),上级下拉随类型自动适配。 */
const typeOptions = [1, 2, 3].map((value) => ({ value, label: MENU_TYPE_LABELS[value]! }))

/**
 * 上级候选随类型变化:按钮的上级必须是菜单;目录和菜单的上级是「顶级」或某个目录。
 * 这样选什么类型都不会提交出后端会拒掉的组合。
 */
const parentOptions = computed(() => {
  const parentType = isButton.value ? 2 : 1
  const options = all.value
    .filter((m) => m.type === parentType)
    .sort((a, b) => a.sort - b.sort || a.name.localeCompare(b.name, 'zh-CN'))
    .map((m) => ({ value: m.id, label: `${'　'.repeat(depthOf(m))}${m.name}` }))
  return isButton.value ? options : [{ value: '0', label: '顶级(无上级)' }, ...options]
})

const modalTitle = computed(() => {
  if (editing.value) return `编辑:${editing.value.name}`
  const parent = form.parentId ? byId.value.get(form.parentId) : undefined
  return parent ? `在「${parent.name}」下新增` : '新增根节点'
})

const BLANK = {
  parentId: '0', type: 2, name: '', permission: '', path: '', component: '', icon: '',
  sort: 0, visible: 1, keepAlive: 1, status: 0,
}

function openCreate(under: MenuResp | null) {
  editing.value = null
  Object.assign(form, BLANK, {
    parentId: under?.id ?? '0',
    // 菜单下只能是按钮;目录下默认新建菜单
    type: under ? (under.type === 2 ? 3 : 2) : 2,
  })
  editOpen.value = true
}

function openEdit(menu: MenuResp) {
  editing.value = menu
  Object.assign(form, {
    parentId: menu.parentId, type: menu.type, name: menu.name, permission: menu.permission ?? '',
    path: menu.path ?? '', component: menu.component ?? '', icon: menu.icon ?? '',
    sort: menu.sort, visible: menu.visible, keepAlive: menu.keepAlive, status: menu.status,
  })
  editOpen.value = true
}

/** 切换类型时把不合法的上级清掉,避免提交出「按钮挂在根下」这类组合。 */
function onTypeChange(event: { target?: { value?: unknown } }) {
  form.type = Number(event.target?.value)
  const parent = form.parentId ? byId.value.get(form.parentId) : undefined
  if (isButton.value) {
    // 按钮的上级必须是菜单:顶级('0')和目录都不行;清成 undefined 才会显示占位符
    if (!parent || parent.type !== 2) form.parentId = undefined
  } else if (!parent || parent.type !== 1) {
    form.parentId = '0'
  }
}

async function save() {
  const button = isButton.value
  if (!form.name.trim()) {
    message.warning('请填写名称')
    return
  }
  if (!editing.value && !form.parentId) {
    message.warning(button ? '请选择按钮所属的菜单' : '请选择上级')
    return
  }
  if (!isDirectory.value && !form.permission.trim()) {
    message.warning(`请填写权限标识,${button ? '按钮' : '菜单'}的权限靠它识别`)
    return
  }
  if (!button && !form.path.trim()) {
    message.warning('请填写路由路径')
    return
  }
  saving.value = true
  try {
    if (editing.value) {
      await api.menus.update(editing.value.id, {
        name: form.name.trim(),
        sort: form.sort,
        status: form.status,
        ...(button ? {} : {
          path: form.path.trim() || undefined,
          component: form.type === 2 ? form.component.trim() || undefined : undefined,
          icon: form.icon.trim() || undefined,
          visible: form.visible,
          keepAlive: form.keepAlive,
        }),
      })
      message.success('已保存,停用/启用会让所有在线用户立即重载权限')
    } else {
      await api.menus.create({
        parentId: form.parentId!,
        name: form.name.trim(),
        type: form.type,
        permission: isDirectory.value ? undefined : form.permission.trim(),
        path: button ? undefined : form.path.trim(),
        component: form.type === 2 ? form.component.trim() || undefined : undefined,
        icon: button ? undefined : form.icon.trim() || undefined,
        sort: form.sort,
        visible: form.visible,
        keepAlive: form.keepAlive,
      })
      message.success(button ? '已创建按钮,已加入平台内置套餐;勾选到角色的菜单树后生效' : '已创建,已加入平台内置套餐;普通租户需要在套餐里勾选后才可使用')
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
  <TablePageLayout>
    <template #actions>
      <Button v-permission="'system:menu:create'" type="primary" data-testid="menu-create" @click="openCreate(null)">新增根节点</Button>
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
        <template v-if="column.key === 'name'">
          {{ record.name }}
          <!-- 归属插件:定义由插件负责,重启时会按插件声明重建,所以这里的编辑是只读的 -->
          <Tag
            v-if="record.pluginId"
            color="purple"
            class="shi-plugin-tag"
            :title="`由插件「${record.pluginId}」声明;名称/路径/权限等定义来自插件,重启时会按插件声明重建`"
          >
            插件 {{ record.pluginId }}
          </Tag>
        </template>
        <template v-else-if="column.key === 'type'">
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
  </TablePageLayout>

  <Modal
    v-model:open="editOpen"
    :title="modalTitle"
    :width="640"
    :confirm-loading="saving"
    @ok="save"
  >
    <!-- 插件菜单:定义在插件里,重启时会被重建;但"开不开/显不显示"是管理员的地盘,不会被覆盖 -->
    <Alert
      v-if="editing?.pluginId"
      type="warning"
      show-icon
      message="该菜单由插件声明"
      :description="`名称、路由、组件、图标、排序会在重启时按插件「${editing.pluginId}」的声明重建;停用、显隐、缓存开关由你决定,不会丢。`"
      style="margin-bottom: 16px"
    />
    <Alert
      v-if="editing"
      type="info"
      show-icon
      message="权限标识、类型、上级创建后不能修改(代码和已有授权都在引用它们);需要变更请删除后重建"
      style="margin-bottom: 16px"
    />
    <Form :model="form" layout="vertical">
      <Row :gutter="16">
        <!-- 类型:目录 / 菜单 / 按钮(实底按钮组,和设计稿一致) -->
        <Col :span="12">
          <Form.Item label="类型" required>
            <Radio.Group
              data-testid="menu-type"
              class="shi-type-group"
              button-style="solid"
              :value="form.type"
              :disabled="!!editing"
              @change="onTypeChange"
            >
              <Radio.Button v-for="opt in typeOptions" :key="opt.value" :value="opt.value">{{ opt.label }}</Radio.Button>
            </Radio.Group>
          </Form.Item>
        </Col>
        <Col :span="12">
          <Form.Item
            v-if="!editing"
            label="上级"
            :required="isButton"
            :extra="isButton ? '按钮只能挂在菜单下' : isDirectory ? '目录挂在顶级或另一个目录下' : '菜单挂在顶级或目录下'"
          >
            <Select
              v-model:value="form.parentId"
              :options="parentOptions"
              :placeholder="isButton ? '请选择所属菜单' : '请选择上级'"
              data-testid="menu-parent"
            />
          </Form.Item>
        </Col>

        <Col :span="12">
          <Form.Item label="名称" required><Input v-model:value="form.name" :maxlength="64" /></Form.Item>
        </Col>
        <Col v-if="!isDirectory" :span="12">
          <Form.Item label="权限标识" required extra="形如 system:user:list,全局唯一">
            <Input v-model:value="form.permission" :disabled="!!editing" :maxlength="128" placeholder="module:resource:action" />
          </Form.Item>
        </Col>

        <Col v-if="!isButton" :span="12">
          <Form.Item label="路由路径" required><Input v-model:value="form.path" :maxlength="200" placeholder="/system/user" /></Form.Item>
        </Col>
        <Col v-if="form.type === 2" :span="12">
          <Form.Item
            label="组件路径"
            :validate-status="componentMissing ? 'warning' : undefined"
            :help="componentMissing ? '前端没有这个文件,菜单不会出现在侧栏' : undefined"
            extra="对应 src/views/<组件路径>.vue,例如 system/user/index"
          >
            <Input v-model:value="form.component" :maxlength="255" placeholder="system/user/index" />
          </Form.Item>
        </Col>

        <Col :span="12">
          <Form.Item label="排序"><InputNumber v-model:value="form.sort" :min="0" :max="9999" /></Form.Item>
        </Col>
        <Col v-if="!isButton" :span="12">
          <Form.Item label="图标" extra="从 Ant Design 图标库里选,留空则不显示">
            <IconPicker v-model="form.icon" />
          </Form.Item>
        </Col>

        <template v-if="!isButton">
          <Col :span="12">
            <Form.Item label="显示在侧栏">
              <Switch :checked="form.visible === 1" @change="(v: boolean | string | number) => (form.visible = v ? 1 : 0)" />
            </Form.Item>
          </Col>
          <Col :span="12">
            <Form.Item label="缓存页面">
              <Switch :checked="form.keepAlive === 1" @change="(v: boolean | string | number) => (form.keepAlive = v ? 1 : 0)" />
            </Form.Item>
          </Col>
        </template>

        <Col v-if="editing" :span="12">
          <Form.Item label="启用" extra="停用后,拥有它的所有在线用户立即失去对应权限">
            <Switch :checked="form.status === 0" @change="(v: boolean | string | number) => (form.status = v ? 0 : 1)" />
          </Form.Item>
        </Col>
      </Row>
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
.shi-danger {
  color: #ff4d4f;
}

/* 插件菜单:定义在插件里,这里只提示归属 */
.shi-plugin-tag {
  margin-left: 6px;
}

/* 类型按钮组撑满半列,三段等分;高度与 Select / Input 对齐 */
.shi-type-group {
  display: flex;
  width: 100%;
}
.shi-type-group :deep(.ant-radio-button-wrapper) {
  flex: 1;
  height: 32px;
  line-height: 30px;
  text-align: center;
}
</style>
