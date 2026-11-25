<script setup lang="ts">
/**
 * 请假申请 —— "流程与业务绑定"的示例业务模块。
 *
 * 这里没有任何工作流字段:业务表只有事由/天数/状态,流程关系存在绑定表里。
 * 业务页面自己发起(create 时后端调 WorkflowFacade.start),自己打开面板办理,
 * 办理完的回调再由引擎写回 leave.status —— 业务代码不需要读引擎表。
 */
import { onMounted, reactive, ref } from 'vue'
import {
  Button, Drawer, Form, Input, InputNumber, Result, Space, Table, Tag, message,
} from 'ant-design-vue'
import { api, ApiError, ErrorCodes } from '@/api'
import type { WorkflowLeave } from '@/api'
import { formatTime } from '@/utils/format'
import { reportError } from '@/utils/report'
import { tablePagination } from '@/utils/table'
import TablePageLayout from '@/components/TablePageLayout.vue'
import TaskPanel from '../components/TaskPanel.vue'
import { INSTANCE_STATUS_COLORS, INSTANCE_STATUS_LABELS } from '../flow'

const LEAVE_STATUS_LABELS: Record<number, string> = { 1: '审批中', 2: '已通过', 3: '已驳回', 4: '已撤回' }
const LEAVE_STATUS_COLORS: Record<number, string> = { 1: 'processing', 2: 'success', 3: 'error', 4: 'default' }

const closed = ref(false)
const closedMessage = ref('')
const rows = ref<WorkflowLeave[]>([])
const total = ref(0)
const loading = ref(false)
const query = reactive({ keyword: '', page: 1, size: 10 })

const columns = [
  { title: '事由', dataIndex: 'title', key: 'title' },
  { title: '天数', dataIndex: 'days', key: 'days', width: 80 },
  { title: '申请人', dataIndex: 'applicantName', key: 'applicantName', width: 110 },
  { title: '审批状态', key: 'status', width: 110 },
  { title: '流程状态', key: 'instanceStatus', width: 110 },
  { title: '申请时间', key: 'createdAt', width: 150 },
  { title: '操作', key: 'action', width: 150 },
]

async function load() {
  loading.value = true
  try {
    const result = await api.workflow.leaves.page({
      keyword: query.keyword.trim() || undefined,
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

function onTableChange(pagination: { current?: number; pageSize?: number }) {
  query.page = pagination.current ?? 1
  query.size = pagination.pageSize ?? query.size
  void load()
}

const createOpen = ref(false)
const creating = ref(false)
const form = reactive({ title: '', days: 1, reason: '' })

function openCreate() {
  form.title = ''
  form.days = 1
  form.reason = ''
  createOpen.value = true
}

async function create() {
  if (!form.title.trim()) {
    message.warning('请填写事由')
    return
  }
  creating.value = true
  try {
    const leave = await api.workflow.leaves.create({
      title: form.title.trim(),
      days: form.days ?? 1,
      reason: form.reason.trim() || undefined,
    })
    createOpen.value = false
    message.success('已提交,流程已自动发起')
    await load()
    openPanel(leave)
  } catch (error) {
    reportError(error)
  } finally {
    creating.value = false
  }
}

const panelOpen = ref(false)
const current = ref<WorkflowLeave | null>(null)

function openPanel(leave: WorkflowLeave) {
  current.value = leave
  panelOpen.value = true
}

async function withdraw(leave: WorkflowLeave) {
  try {
    await api.workflow.leaves.withdraw(leave.id, '申请人撤回')
    message.success('已撤回')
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
          <Input v-model:value="query.keyword" placeholder="事由 / 申请人" allow-clear :maxlength="64" />
        </Form.Item>
        <Form.Item>
          <Space :size="8">
            <Button type="primary" html-type="submit">查询</Button>
            <Button @click="load">刷新</Button>
          </Space>
        </Form.Item>
      </Form>
    </template>

    <template #actions>
      <Button v-permission="'plugin:workflow:leave:create'" type="primary" @click="openCreate">请假申请</Button>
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
          <Tag :color="LEAVE_STATUS_COLORS[record.status]">
            {{ LEAVE_STATUS_LABELS[record.status] ?? record.status }}
          </Tag>
        </template>
        <template v-else-if="column.key === 'instanceStatus'">
          <Tag v-if="record.instanceStatus" :color="INSTANCE_STATUS_COLORS[record.instanceStatus]">
            {{ INSTANCE_STATUS_LABELS[record.instanceStatus] }}
          </Tag>
          <span v-else class="wf-muted">-</span>
        </template>
        <template v-else-if="column.key === 'createdAt'">{{ formatTime(record.createdAt) }}</template>
        <template v-else-if="column.key === 'action'">
          <Space :size="8">
            <a @click="openPanel(record as WorkflowLeave)">流程</a>
            <a
              v-if="record.status === 1"
              v-permission="'plugin:workflow:instance:withdraw'"
              class="wf-danger"
              @click="withdraw(record as WorkflowLeave)"
            >
              撤回
            </a>
          </Space>
        </template>
      </template>
    </Table>
  </TablePageLayout>

  <Modal v-model:open="createOpen" title="请假申请" :confirm-loading="creating" @ok="create">
    <Form layout="vertical">
      <Form.Item label="事由" required>
        <Input v-model:value="form.title" placeholder="例如 家中有事" :maxlength="128" />
      </Form.Item>
      <Form.Item label="请假天数" required>
        <InputNumber v-model:value="form.days" :min="1" :max="30" style="width: 100%" />
      </Form.Item>
      <Form.Item label="说明">
        <Input.TextArea v-model:value="form.reason" :rows="3" :maxlength="255" />
      </Form.Item>
      <p class="wf-tip">
        提交后自动发起「请假审批」:部门主管审批;超过 3 天再走人事备案。流程进度直接在下面这个抽屉里看。
      </p>
    </Form>
  </Modal>

  <Drawer v-model:open="panelOpen" :title="current ? current.title : '流程'" width="720">
    <template v-if="current">
      <div class="wf-leave-head">
        <span>请假 {{ current.days }} 天</span>
        <span class="wf-muted"> · {{ current.applicantName || '-' }} · {{ formatTime(current.createdAt) }}</span>
      </div>
      <TaskPanel biz-type="leave" :biz-id="current.id" @changed="load" />
    </template>
  </Drawer>
</template>

<style scoped>
.wf-muted {
  color: var(--shi-text-muted);
  font-size: 12px;
}

.wf-danger {
  color: #ff4d4f;
}

.wf-tip {
  margin: 0;
  font-size: 12px;
  line-height: 1.6;
  color: var(--shi-text-muted);
}

.wf-leave-head {
  margin-bottom: 12px;
  padding: 8px 10px;
  border-radius: 8px;
  background: var(--shi-surface-2);
  font-size: 13px;
}
</style>
