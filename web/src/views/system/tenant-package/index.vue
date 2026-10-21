<script setup lang="ts">
import { api } from '@/api'
import type { MenuNodeResp, PackageResp } from '@/api'
import { Alert, Button, Drawer, Form, Input, Popconfirm, Space, Switch, Table, Tag, message } from 'ant-design-vue'
import { ReloadOutlined } from '@ant-design/icons-vue'
import { onMounted, reactive, ref } from 'vue'
import AuditHistoryDrawer from '@/components/AuditHistoryDrawer.vue'
import MenuTreePicker from '@/components/MenuTreePicker.vue'
import TablePageLayout from '@/components/TablePageLayout.vue'
import { reportError } from '@/utils/report'
import { tablePagination } from '@/utils/table'

const rows = ref<PackageResp[]>([])
const total = ref(0)
const loading = ref(false)
const query = reactive({ keyword: '', page: 1, size: 10 })

const columns = [
  { title: '名称', dataIndex: 'name', key: 'name' },
  { title: '类型', key: 'builtin', width: 90 },
  { title: '使用租户数', dataIndex: 'tenantCount', key: 'tenantCount', width: 110 },
  { title: '状态', key: 'status', width: 90 },
  { title: '备注', dataIndex: 'remark', key: 'remark', ellipsis: true },
  { title: '操作', key: 'action', width: 200 },
]

async function load() {
  loading.value = true
  try {
    const result = await api.packages.page({ keyword: query.keyword.trim(), page: query.page, size: query.size })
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

const editing = ref<PackageResp | null>(null)
const editOpen = ref(false)
const editLoading = ref(false)
const saving = ref(false)
const menus = ref<MenuNodeResp[]>([])
const checked = ref<string[]>([])
const form = reactive({ name: '', status: 0, remark: '' })

async function openEditor(pkg: PackageResp | null) {
  editing.value = pkg
  Object.assign(form, { name: pkg?.name ?? '', status: pkg?.status ?? 0, remark: pkg?.remark ?? '' })
  checked.value = []
  editOpen.value = true
  // 内置套餐的菜单随菜单增删自动维护,不加载也不允许编辑
  if (pkg?.builtin) return
  editLoading.value = true
  try {
    const [options, detail] = await Promise.all([api.packages.menuOptions(), pkg ? api.packages.get(pkg.id) : Promise.resolve(null)])
    menus.value = options
    // 套餐里残留的平台专属菜单不在可选范围内,不要带回去
    const selectable = new Set(options.map((m) => m.id))
    checked.value = (detail?.menuIds ?? []).filter((id) => selectable.has(id))
  } catch (error) {
    reportError(error)
    editOpen.value = false
  } finally {
    editLoading.value = false
  }
}

async function save() {
  if (!form.name.trim()) {
    message.warning('请填写套餐名称')
    return
  }
  saving.value = true
  try {
    if (editing.value) {
      await api.packages.update(editing.value.id, {
        name: form.name.trim(),
        remark: form.remark.trim(),
        ...(editing.value.builtin ? {} : { status: form.status, menuIds: checked.value }),
      })
    } else {
      await api.packages.create({ name: form.name.trim(), remark: form.remark.trim() || undefined, menuIds: checked.value })
    }
    editOpen.value = false
    message.success(editing.value ? '已保存,使用该套餐的租户的授权已同步' : '已创建')
    await load()
  } catch (error) {
    reportError(error)
  } finally {
    saving.value = false
  }
}

async function remove(pkg: PackageResp) {
  try {
    await api.packages.remove(pkg.id)
    message.success('已删除')
    await load()
  } catch (error) {
    reportError(error)
  }
}

const history = ref<PackageResp | null>(null)

onMounted(load)
</script>

<template>
  <TablePageLayout>
    <template #search>
      <Form :model="query" layout="inline" @finish="search">
        <Form.Item label="关键字">
          <Input v-model:value="query.keyword" placeholder="套餐名称" allow-clear :maxlength="64" />
        </Form.Item>
        <Form.Item>
          <Space :size="8">
            <Button type="primary" html-type="submit" data-testid="package-search">查询</Button>
            <Button @click="reset">重置</Button>
          </Space>
        </Form.Item>
      </Form>
    </template>

    <template #actions>
      <Button v-permission="'system:tenant-package:create'" type="primary" data-testid="package-create" @click="openEditor(null)">新增套餐</Button>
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
        <template v-if="column.key === 'builtin'">
          <Tag :color="record.builtin ? 'purple' : 'default'">{{ record.builtin ? '内置' : '自定义' }}</Tag>
        </template>
        <template v-else-if="column.key === 'status'">
          <Tag :color="record.status === 0 ? 'success' : 'default'">{{ record.status === 0 ? '启用' : '停用' }}</Tag>
        </template>
        <template v-else-if="column.key === 'action'">
          <Space :size="8">
            <a v-permission="'system:tenant-package:update'" data-testid="package-edit" @click="openEditor(record as PackageResp)">编辑</a>
            <a v-permission="'audit:history:view'" @click="history = record as PackageResp">变更历史</a>
            <Popconfirm v-if="!record.builtin" title="确认删除该套餐?" @confirm="remove(record as PackageResp)">
              <a v-permission="'system:tenant-package:delete'" class="shi-danger" data-testid="package-delete">删除</a>
            </Popconfirm>
          </Space>
        </template>
      </template>
    </Table>
  </TablePageLayout>

  <Drawer :open="editOpen" :title="editing ? `编辑套餐:${editing.name}` : '新增套餐'" :width="520" @close="editOpen = false">
    <Alert
      v-if="editing?.builtin"
      type="info"
      show-icon
      message="平台内置套餐包含全部菜单,随菜单增删自动维护,只能修改名称和备注"
      style="margin-bottom: 16px"
    />
    <Alert
      v-else-if="editing && editing.tenantCount > 0"
      type="warning"
      show-icon
      :message="`有 ${editing.tenantCount} 个租户正在使用该套餐:保存后立即生效,被移除菜单的权限会从这些租户的所有角色中收回`"
      style="margin-bottom: 16px"
    />
    <Form :model="form" layout="vertical">
      <Form.Item label="名称" required><Input v-model:value="form.name" placeholder="套餐名称" :maxlength="64" /></Form.Item>
      <Form.Item v-if="editing && !editing.builtin" label="启用" extra="停用后不能再分配给租户,已使用它的租户不受影响">
        <Switch :checked="form.status === 0" @change="(v: boolean | string | number) => (form.status = v ? 0 : 1)" />
      </Form.Item>
      <Form.Item label="备注"><Input v-model:value="form.remark" placeholder="备注" :maxlength="255" /></Form.Item>
    </Form>

    <template v-if="!editing?.builtin">
      <h4>包含的菜单与按钮权限</h4>
      <p class="shi-hint">套餐是租户权限的上限。平台专属功能(菜单、租户、套餐、安全体检管理)不能加入套餐。</p>
      <MenuTreePicker v-model="checked" :menus="menus" />
    </template>

    <template #footer>
      <Space>
        <Button @click="editOpen = false">取消</Button>
        <Button type="primary" :loading="saving || editLoading" data-testid="package-save" @click="save">保存</Button>
      </Space>
    </template>
  </Drawer>

  <AuditHistoryDrawer
    :open="!!history"
    biz-type="tenant-package"
    :biz-id="history?.id ?? ''"
    :title="`变更历史:${history?.name ?? ''}`"
    @update:open="history = null"
  />
</template>

<style scoped>
.shi-danger {
  color: #ff4d4f;
}
.shi-hint {
  color: rgba(0, 0, 0, 0.45);
  margin-bottom: 8px;
}
</style>
