<script setup lang="ts">
/**
 * 示例插件页面。
 *
 * 这个页面属于"宿主前端",不是插件 jar 里的资源——前端目前没有做插件化(见 docs/05 第 6 节):
 * 插件提供后端能力 + 菜单声明,页面放在 `src/views/` 下、由菜单里的 component 指向它。
 * 菜单由插件自己注册(PluginMenuContributor),所以这里不用改路由表。
 */
import { api } from '@/api'
import { ApiError, ErrorCodes, type GadgetResp } from '@/api'
import { Button, Form, Input, Modal, Popconfirm, Result, Space, Table, Tag, message } from 'ant-design-vue'
import { onMounted, reactive, ref } from 'vue'
import { formatTime } from '@/utils/format'
import TablePageLayout from '@/components/TablePageLayout.vue'
import { reportError } from '@/utils/report'
import { tablePagination } from '@/utils/table'

/** 插件被卸载后(菜单还在、接口已不在),这里要给出明确说明,而不是一句"请求失败"。 */
const closed = ref(false)
const closedMessage = ref('')

const rows = ref<GadgetResp[]>([])
const total = ref(0)
const loading = ref(false)
const query = reactive({ keyword: '', page: 1, size: 10 })

const columns = [
  { title: '名称', dataIndex: 'name', key: 'name' },
  { title: '规格', dataIndex: 'spec', key: 'spec', ellipsis: true },
  { title: '状态', key: 'status', width: 100 },
  { title: '更新时间', key: 'updatedAt', width: 150 },
  { title: '操作', key: 'action', width: 130 },
]

async function load() {
  loading.value = true
  try {
    const result = await api.gadgets.page({ keyword: query.keyword.trim(), page: query.page, size: query.size })
    rows.value = result.records
    total.value = result.total
    closed.value = false
  } catch (error) {
    // 后端在插件卸载后会返回 4404:这不是一次"请求失败",而是这个模块被下线了
    if (error instanceof ApiError && error.code === ErrorCodes.MODULE_CLOSED) {
      closed.value = true
      closedMessage.value = error.message
      return
    }
    reportError(error)
  } finally {
    loading.value = false
  }
}

function search() {
  query.page = 1
  void load()
}

function reset() {
  query.keyword = ''
  search()
}

function onTableChange(pagination: { current?: number; pageSize?: number }) {
  query.page = pagination.current ?? 1
  query.size = pagination.pageSize ?? query.size
  void load()
}

const editing = ref<GadgetResp | null>(null)
const editOpen = ref(false)
const saving = ref(false)
const form = reactive({ name: '', spec: '', status: 0, remark: '' })

function openCreate() {
  editing.value = null
  Object.assign(form, { name: '', spec: '', status: 0, remark: '' })
  editOpen.value = true
}

function openEdit(gadget: GadgetResp) {
  editing.value = gadget
  Object.assign(form, {
    name: gadget.name,
    spec: gadget.spec ?? '',
    status: gadget.status,
    remark: gadget.remark ?? '',
  })
  editOpen.value = true
}

async function save() {
  if (!form.name.trim()) {
    message.warning('请填写名称')
    return
  }
  saving.value = true
  try {
    if (editing.value) {
      await api.gadgets.update(editing.value.id, {
        name: form.name.trim(),
        spec: form.spec.trim(),
        status: form.status,
        remark: form.remark.trim(),
      })
    } else {
      await api.gadgets.create({
        name: form.name.trim(),
        spec: form.spec.trim() || undefined,
        remark: form.remark.trim() || undefined,
      })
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

async function remove(gadget: GadgetResp) {
  try {
    await api.gadgets.remove(gadget.id)
    message.success('已删除')
    await load()
  } catch (error) {
    reportError(error)
  }
}

onMounted(load)
</script>

<template>
  <Result
    v-if="closed"
    status="warning"
    title="该模块已关闭"
    :sub-title="closedMessage || '请求的模块未安装或已下线,请联系管理员'"
  />

  <TablePageLayout v-else>
    <template #search>
      <Form :model="query" layout="inline" @finish="search">
        <Form.Item label="关键字">
          <Input v-model:value="query.keyword" placeholder="名称 / 规格" allow-clear :maxlength="100" />
        </Form.Item>
        <Form.Item>
          <Space :size="8">
            <Button type="primary" html-type="submit" data-testid="gadget-search">查询</Button>
            <Button @click="reset">重置</Button>
          </Space>
        </Form.Item>
      </Form>
    </template>

    <template #actions>
      <Button v-permission="'plugin:demo:gadget:create'" type="primary" data-testid="gadget-create" @click="openCreate">
        新增示例
      </Button>
    </template>

    <template #extra>
      <Button type="text" title="刷新" :loading="loading" @click="load">刷新</Button>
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
        <template v-if="column.key === 'status'">
          <Tag :color="record.status === 0 ? 'success' : 'default'">{{ record.status === 0 ? '启用' : '停用' }}</Tag>
        </template>
        <template v-else-if="column.key === 'updatedAt'">{{ formatTime(record.updatedAt) }}</template>
        <template v-else-if="column.key === 'action'">
          <Space :size="8">
            <a v-permission="'plugin:demo:gadget:update'" @click="openEdit(record as GadgetResp)">编辑</a>
            <Popconfirm title="确认删除该示例?" @confirm="remove(record as GadgetResp)">
              <a v-permission="'plugin:demo:gadget:delete'" class="shi-danger">删除</a>
            </Popconfirm>
          </Space>
        </template>
      </template>
    </Table>
  </TablePageLayout>

  <Modal v-model:open="editOpen" :title="editing ? '编辑示例' : '新增示例'" :confirm-loading="saving" @ok="save">
    <Form :model="form" layout="vertical">
      <Form.Item label="名称" required><Input v-model:value="form.name" placeholder="名称" :maxlength="64" /></Form.Item>
      <Form.Item label="规格"><Input v-model:value="form.spec" placeholder="规格" :maxlength="128" /></Form.Item>
      <Form.Item v-if="editing" label="状态">
        <Space :size="16">
          <a :class="{ 'shi-active': form.status === 0 }" @click="form.status = 0">启用</a>
          <a :class="{ 'shi-active': form.status === 1 }" @click="form.status = 1">停用</a>
        </Space>
      </Form.Item>
      <Form.Item label="备注"><Input v-model:value="form.remark" placeholder="备注" :maxlength="255" /></Form.Item>
    </Form>
  </Modal>
</template>

<style scoped>
.shi-danger {
  color: #ff4d4f;
}

.shi-active {
  color: #1677ff;
  font-weight: 600;
}
</style>
