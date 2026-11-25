<script setup lang="ts">
/**
 * 待办中心。
 *
 * 说明:这不是流程的全部入口。业务页面(例如请假列表)可以把 TaskPanel 内嵌进自己的详情页,
 * 用同一套 /tasks 接口办理——"待办中心"只是没有业务页面时的兜底入口。
 */
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import {
  Button, Form, Input, Modal, Radio, Result, Space, Table, Tag, message,
} from 'ant-design-vue'
import { api, ApiError, ErrorCodes } from '@/api'
import type { WorkflowTask } from '@/api'
import { formatTime } from '@/utils/format'
import { reportError } from '@/utils/report'
import { tablePagination } from '@/utils/table'
import TablePageLayout from '@/components/TablePageLayout.vue'
import { INSTANCE_STATUS_COLORS, INSTANCE_STATUS_LABELS, TASK_STATUS_LABELS } from '../flow'

const router = useRouter()

const closed = ref(false)
const closedMessage = ref('')
const rows = ref<WorkflowTask[]>([])
const total = ref(0)
const loading = ref(false)
const scope = ref<'todo' | 'done'>('todo')
const query = reactive({ keyword: '', page: 1, size: 10 })

const columns = [
  { title: '任务', key: 'taskName' },
  { title: '流程', key: 'defName', width: 150 },
  { title: '业务单号', key: 'businessKey', width: 160 },
  { title: '节点', dataIndex: 'nodeName', key: 'nodeName', width: 140 },
  { title: '状态', key: 'status', width: 100 },
  { title: '到达时间', key: 'createdAt', width: 150 },
  { title: '操作', key: 'action', width: 130 },
]

async function load() {
  loading.value = true
  try {
    const result = await api.workflow.tasks.page({
      scope: scope.value,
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

function switchScope(next: 'todo' | 'done') {
  scope.value = next
  query.page = 1
  void load()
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

function view(task: WorkflowTask) {
  void router.push({ path: '/plugin-workflow/instance', query: { instanceId: task.instanceId } })
}

const completeOpen = ref(false)
const completing = ref(false)
const current = ref<WorkflowTask | null>(null)
const completeForm = reactive({ outcome: 'APPROVE' as 'APPROVE' | 'REJECT', comment: '' })

function openComplete(task: WorkflowTask, outcome: 'APPROVE' | 'REJECT') {
  current.value = task
  completeForm.outcome = outcome
  completeForm.comment = ''
  completeOpen.value = true
}

async function submitComplete() {
  if (!current.value) return
  if (completeForm.outcome === 'REJECT' && !completeForm.comment.trim()) {
    message.warning('驳回请填写意见')
    return
  }
  completing.value = true
  try {
    await api.workflow.tasks.complete(current.value.id, {
      outcome: completeForm.outcome,
      comment: completeForm.comment.trim() || undefined,
    })
    message.success(completeForm.outcome === 'APPROVE' ? '已通过' : '已驳回')
    completeOpen.value = false
    await load()
  } catch (error) {
    reportError(error)
  } finally {
    completing.value = false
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
          <Input v-model:value="query.keyword" placeholder="任务 / 流程 / 单号" allow-clear :maxlength="64" />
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
      <Space :size="0" class="wf-switch">
        <Button :type="scope === 'todo' ? 'primary' : 'default'" size="small" @click="switchScope('todo')">我的待办</Button>
        <Button :type="scope === 'done' ? 'primary' : 'default'" size="small" @click="switchScope('done')">我的已办</Button>
      </Space>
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
        <template v-if="column.key === 'taskName'">
          {{ record.taskName || record.nodeName }}
          <div class="wf-muted">{{ record.assigneeName || '候选人池' }}</div>
        </template>
        <template v-else-if="column.key === 'defName'">
          {{ record.defName }}
          <div v-if="record.instanceStatus" class="wf-muted">
            <Tag :color="INSTANCE_STATUS_COLORS[record.instanceStatus]">
              {{ INSTANCE_STATUS_LABELS[record.instanceStatus] }}
            </Tag>
          </div>
        </template>
        <template v-else-if="column.key === 'businessKey'">
          <code class="wf-key">{{ record.businessKey || '-' }}</code>
        </template>
        <template v-else-if="column.key === 'status'">
          <Tag :color="record.status === 'PENDING' ? 'processing' : (record.status === 'REJECTED' ? 'error' : 'success')">
            {{ TASK_STATUS_LABELS[record.status] ?? record.status }}
          </Tag>
        </template>
        <template v-else-if="column.key === 'createdAt'">{{ formatTime(record.createdAt) }}</template>
        <template v-else-if="column.key === 'action'">
          <Space :size="8">
            <template v-if="record.status === 'PENDING'">
              <a v-permission="'plugin:workflow:task:complete'" @click="openComplete(record as WorkflowTask, 'APPROVE')">通过</a>
              <a v-permission="'plugin:workflow:task:complete'" class="wf-danger" @click="openComplete(record as WorkflowTask, 'REJECT')">驳回</a>
            </template>
            <a @click="view(record as WorkflowTask)">查看</a>
          </Space>
        </template>
      </template>
    </Table>
  </TablePageLayout>

  <Modal v-model:open="completeOpen" title="办理任务" :confirm-loading="completing" @ok="submitComplete">
    <div v-if="current" class="wf-task-head">
      <div><strong>{{ current.taskName || current.nodeName }}</strong> · {{ current.defName }}</div>
      <div class="wf-muted">业务单号:{{ current.businessKey || '-' }}</div>
    </div>
    <Form layout="vertical">
      <Form.Item label="处理结果">
        <Radio.Group v-model:value="completeForm.outcome">
          <Radio.Button value="APPROVE">通过</Radio.Button>
          <Radio.Button value="REJECT">驳回</Radio.Button>
        </Radio.Group>
      </Form.Item>
      <Form.Item label="意见" :required="completeForm.outcome === 'REJECT'">
        <Input.TextArea v-model:value="completeForm.comment" :rows="3" :maxlength="500" show-count />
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

.wf-muted {
  color: var(--shi-text-muted);
  font-size: 12px;
}

.wf-danger {
  color: #ff4d4f;
}

.wf-task-head {
  margin-bottom: 12px;
  padding: 8px 10px;
  border-radius: 8px;
  background: var(--shi-surface-2);
  font-size: 13px;
}

.wf-switch :deep(.ant-btn:first-child) {
  border-top-right-radius: 0;
  border-bottom-right-radius: 0;
}

.wf-switch :deep(.ant-btn:last-child) {
  border-top-left-radius: 0;
  border-bottom-left-radius: 0;
}
</style>
