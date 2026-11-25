<script setup lang="ts">
/**
 * 流程定义列表。
 *
 * 一个 key = 一张逻辑流程;版本快照与发布在详情/设计器里操作。列表只做三件事:
 * 进设计器、发布当前草稿、删除(运行中的实例不让删)。
 */
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import {
  Button, Form, Input, Modal, Popconfirm, Result, Select, Space, Table, Tag, message,
} from 'ant-design-vue'
import { api, ApiError, ErrorCodes } from '@/api'
import type { WorkflowDefinition } from '@/api'
import { formatTime } from '@/utils/format'
import { reportError } from '@/utils/report'
import { tablePagination } from '@/utils/table'
import TablePageLayout from '@/components/TablePageLayout.vue'
import { emptyFlow, leaveTemplate } from '../flow'

const router = useRouter()

const closed = ref(false)
const closedMessage = ref('')
const rows = ref<WorkflowDefinition[]>([])
const total = ref(0)
const loading = ref(false)
const query = reactive({ keyword: '', status: undefined as number | undefined, page: 1, size: 10 })

const columns = [
  { title: '流程名称', dataIndex: 'name', key: 'name' },
  { title: 'Key', key: 'key', width: 170 },
  { title: '分类', dataIndex: 'category', key: 'category', width: 110 },
  { title: '状态', key: 'status', width: 110 },
  { title: '版本', key: 'version', width: 120 },
  { title: '更新时间', key: 'updatedAt', width: 150 },
  { title: '操作', key: 'action', width: 210 },
]

async function load() {
  loading.value = true
  try {
    const result = await api.workflow.definitions.page({
      keyword: query.keyword.trim() || undefined,
      status: query.status,
      page: query.page,
      size: query.size,
    })
    rows.value = result.records
    total.value = result.total
    closed.value = false
  } catch (error) {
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
  query.status = undefined
  search()
}

function onTableChange(pagination: { current?: number; pageSize?: number }) {
  query.page = pagination.current ?? 1
  query.size = pagination.pageSize ?? query.size
  void load()
}

const createOpen = ref(false)
const creating = ref(false)
const form = reactive({ key: '', name: '', category: '', remark: '', template: 'blank' })

function openCreate() {
  Object.assign(form, { key: '', name: '', category: '', remark: '', template: 'blank' })
  createOpen.value = true
}

async function create() {
  if (!form.key.trim() || !form.name.trim()) {
    message.warning('请填写 key 与名称')
    return
  }
  creating.value = true
  try {
    const flow = form.template === 'leave' ? leaveTemplate() : emptyFlow(form.key.trim(), form.name.trim())
    flow.key = form.key.trim()
    flow.name = form.name.trim()
    const created = await api.workflow.definitions.create({
      key: form.key.trim(),
      name: form.name.trim(),
      category: form.category.trim() || undefined,
      remark: form.remark.trim() || undefined,
      flowJson: JSON.stringify(flow, null, 2),
    })
    createOpen.value = false
    message.success('已创建,进入设计器')
    await router.push({ path: '/plugin-workflow/designer', query: { id: created.id } })
  } catch (error) {
    reportError(error)
  } finally {
    creating.value = false
  }
}

function design(definition: WorkflowDefinition) {
  void router.push({ path: '/plugin-workflow/designer', query: { id: definition.id } })
}

async function publish(definition: WorkflowDefinition) {
  try {
    await api.workflow.definitions.publish(definition.id)
    message.success('已发布')
    await load()
  } catch (error) {
    reportError(error)
  }
}

async function remove(definition: WorkflowDefinition) {
  try {
    await api.workflow.definitions.remove(definition.id)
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
          <Input v-model:value="query.keyword" placeholder="名称 / Key" allow-clear :maxlength="64" />
        </Form.Item>
        <Form.Item label="状态">
          <Select
            v-model:value="query.status"
            style="width: 130px"
            allow-clear
            placeholder="全部"
            :options="[{ value: 1, label: '已发布' }, { value: 0, label: '未发布' }]"
          />
        </Form.Item>
        <Form.Item>
          <Space :size="8">
            <Button type="primary" html-type="submit">查询</Button>
            <Button @click="reset">重置</Button>
          </Space>
        </Form.Item>
      </Form>
    </template>

    <template #actions>
      <Button v-permission="'plugin:workflow:definition:create'" type="primary" @click="openCreate">新建流程</Button>
    </template>

    <template #extra>
      <Button type="text" :loading="loading" @click="load">刷新</Button>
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
        <template v-if="column.key === 'key'">
          <code class="wf-key">{{ record.key }}</code>
        </template>
        <template v-else-if="column.key === 'status'">
          <Tag :color="record.status === 1 ? 'success' : 'default'">
            {{ record.status === 1 ? '已发布' : '未发布' }}
          </Tag>
        </template>
        <template v-else-if="column.key === 'version'">
          <span class="wf-version">
            v{{ record.latestVersion }}
            <span v-if="record.publishedVersion" class="wf-muted"> · 生效 v{{ record.publishedVersion }}</span>
            <span v-else class="wf-muted"> · 未发布</span>
          </span>
        </template>
        <template v-else-if="column.key === 'updatedAt'">{{ formatTime(record.updatedAt) }}</template>
        <template v-else-if="column.key === 'action'">
          <Space :size="8">
            <a v-permission="'plugin:workflow:definition:update'" @click="design(record as WorkflowDefinition)">设计</a>
            <a v-permission="'plugin:workflow:definition:publish'" @click="publish(record as WorkflowDefinition)">发布</a>
            <Popconfirm title="确认删除该流程定义?(运行中的实例会被拦下)" @confirm="remove(record as WorkflowDefinition)">
              <a v-permission="'plugin:workflow:definition:delete'" class="wf-danger">删除</a>
            </Popconfirm>
          </Space>
        </template>
      </template>
    </Table>
  </TablePageLayout>

  <Modal v-model:open="createOpen" title="新建流程" :confirm-loading="creating" @ok="create">
    <Form :model="form" layout="vertical">
      <Form.Item label="流程 Key" required>
        <Input v-model:value="form.key" placeholder="例如 leave_approval(字母开头,全站唯一)" :maxlength="64" />
      </Form.Item>
      <Form.Item label="流程名称" required>
        <Input v-model:value="form.name" placeholder="例如 请假审批" :maxlength="128" />
      </Form.Item>
      <Form.Item label="分类">
        <Input v-model:value="form.category" placeholder="例如 人事" :maxlength="64" />
      </Form.Item>
      <Form.Item label="初始模板">
        <Select
          v-model:value="form.template"
          :options="[
            { value: 'blank', label: '空白流程(开始 → 结束)' },
            { value: 'leave', label: '请假审批示例(含条件分支)' },
          ]"
        />
      </Form.Item>
      <Form.Item label="备注">
        <Input v-model:value="form.remark" :maxlength="255" />
      </Form.Item>
    </Form>
  </Modal>
</template>

<style scoped>
.wf-key {
  padding: 1px 6px;
  border-radius: 4px;
  background: var(--shi-surface-2);
  font-size: 12px;
}

.wf-version {
  font-size: 12px;
}

.wf-muted {
  color: var(--shi-text-muted);
}

.wf-danger {
  color: #ff4d4f;
}
</style>
