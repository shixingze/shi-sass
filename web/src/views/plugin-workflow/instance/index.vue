<script setup lang="ts">
/**
 * 流程实例列表 + 只读详情。
 *
 * 详情里的流程图带进度着色,节点状态由后端根据 token 与流转记录算好;
 * 这里不做"轮询推演",避免前端和后端各算一套状态。
 */
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import {
  Button, Descriptions, Drawer, Form, Input, Result, Select, Space, Table, Tag, Timeline, message,
} from 'ant-design-vue'
import { api, ApiError, ErrorCodes } from '@/api'
import type { WorkflowInstance, WorkflowInstanceDetail } from '@/api'
import { formatTime } from '@/utils/format'
import { reportError } from '@/utils/report'
import { tablePagination } from '@/utils/table'
import TablePageLayout from '@/components/TablePageLayout.vue'
import FlowViewer from '../components/FlowViewer.vue'
import {
  ACTION_LABELS, INSTANCE_STATUS_COLORS, INSTANCE_STATUS_LABELS, TASK_STATUS_LABELS, parseFlow,
} from '../flow'

const routes = useRoute()
const closed = ref(false)
const closedMessage = ref('')
const rows = ref<WorkflowInstance[]>([])
const total = ref(0)
const loading = ref(false)
const query = reactive({ keyword: '', status: undefined as string | undefined, page: 1, size: 10 })

const columns = [
  { title: '业务单号', dataIndex: 'businessKey', key: 'businessKey', width: 180 },
  { title: '流程', key: 'defName' },
  { title: '发起人', dataIndex: 'starterName', key: 'starterName', width: 110 },
  { title: '当前节点', key: 'currentNodes', width: 170 },
  { title: '状态', key: 'status', width: 110 },
  { title: '发起时间', key: 'startedAt', width: 150 },
  { title: '操作', key: 'action', width: 110 },
]

const statusOptions = Object.entries(INSTANCE_STATUS_LABELS).map(([value, label]) => ({ value, label }))

async function load() {
  loading.value = true
  try {
    const result = await api.workflow.instances.page({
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

const drawerOpen = ref(false)
const detail = ref<WorkflowInstanceDetail | null>(null)
const detailLoading = ref(false)
const flow = computed(() => (detail.value ? parseFlow(detail.value.flowJson) : null))

async function openDetailById(id: string) {
  drawerOpen.value = true
  detailLoading.value = true
  detail.value = null
  try {
    detail.value = await api.workflow.instances.get(id)
  } catch (error) {
    reportError(error)
  } finally {
    detailLoading.value = false
  }
}

function openDetail(instance: WorkflowInstance) {
  void openDetailById(instance.id)
}

async function withdraw() {
  if (!detail.value) return
  try {
    await api.workflow.instances.withdraw(detail.value.instance.id, '管理员撤回')
    message.success('已撤回')
    drawerOpen.value = false
    await load()
  } catch (error) {
    reportError(error)
  }
}

const variablesText = computed(() =>
  detail.value ? JSON.stringify(detail.value.variables, null, 2) : '{}',
)

const taskColumns = [
  { title: '节点', dataIndex: 'nodeName', key: 'nodeName' },
  { title: '办理人', key: 'assignee' },
  { title: '状态', key: 'status', width: 100 },
  { title: '完成时间', key: 'completedAt', width: 150 },
]

onMounted(async () => {
  await load()
  const instanceId = routes.query.instanceId
  if (typeof instanceId === 'string' && instanceId) {
    await openDetailById(instanceId)
  }
})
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
          <Input v-model:value="query.keyword" placeholder="单号 / 流程 / 发起人" allow-clear :maxlength="64" />
        </Form.Item>
        <Form.Item label="状态">
          <Select v-model:value="query.status" style="width: 140px" allow-clear placeholder="全部" :options="statusOptions" />
        </Form.Item>
        <Form.Item>
          <Space :size="8">
            <Button type="primary" html-type="submit">查询</Button>
            <Button @click="reset">重置</Button>
          </Space>
        </Form.Item>
      </Form>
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
        <template v-if="column.key === 'businessKey'">
          <code class="wf-key">{{ record.businessKey || '-' }}</code>
        </template>
        <template v-else-if="column.key === 'defName'">
          {{ record.defName }}
          <span class="wf-muted">v{{ record.defVersion }}</span>
        </template>
        <template v-else-if="column.key === 'currentNodes'">
          <Tag v-if="record.currentNodes" color="blue">{{ record.currentNodes }}</Tag>
          <span v-else class="wf-muted">-</span>
        </template>
        <template v-else-if="column.key === 'status'">
          <Tag :color="INSTANCE_STATUS_COLORS[record.status]">
            {{ INSTANCE_STATUS_LABELS[record.status] ?? record.status }}
          </Tag>
        </template>
        <template v-else-if="column.key === 'startedAt'">{{ formatTime(record.startedAt) }}</template>
        <template v-else-if="column.key === 'action'">
          <a @click="openDetail(record as WorkflowInstance)">详情</a>
        </template>
      </template>
    </Table>
  </TablePageLayout>

  <Drawer v-model:open="drawerOpen" title="流程详情" width="780" :loading="detailLoading">
    <template v-if="detail && flow">
      <Descriptions :column="2" size="small" bordered>
        <Descriptions.Item label="流程">{{ detail.instance.defName }} v{{ detail.instance.defVersion }}</Descriptions.Item>
        <Descriptions.Item label="状态">
          <Tag :color="INSTANCE_STATUS_COLORS[detail.instance.status]">
            {{ INSTANCE_STATUS_LABELS[detail.instance.status] ?? detail.instance.status }}
          </Tag>
        </Descriptions.Item>
        <Descriptions.Item label="业务单号">{{ detail.instance.businessKey || '-' }}</Descriptions.Item>
        <Descriptions.Item label="发起人">{{ detail.instance.starterName || '-' }}</Descriptions.Item>
        <Descriptions.Item label="当前节点">{{ detail.instance.currentNodes || '-' }}</Descriptions.Item>
        <Descriptions.Item label="发起时间">{{ formatTime(detail.instance.startedAt) }}</Descriptions.Item>
      </Descriptions>

      <div class="wf-section">
        <FlowViewer :flow="flow" :node-states="detail.nodeStates" :tasks="detail.tasks" />
      </div>

      <div class="wf-section">
        <h4 class="wf-section__title">任务</h4>
        <Table :columns="taskColumns" :data-source="detail.tasks" row-key="id" size="small" :pagination="false">
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'assignee'">
              {{ record.assigneeName || '候选人池' }}
            </template>
            <template v-else-if="column.key === 'status'">
              <Tag :color="record.status === 'PENDING' ? 'processing' : (record.status === 'REJECTED' ? 'error' : 'success')">
                {{ TASK_STATUS_LABELS[record.status] ?? record.status }}
              </Tag>
            </template>
            <template v-else-if="column.key === 'completedAt'">{{ formatTime(record.completedAt) }}</template>
          </template>
        </Table>
      </div>

      <div class="wf-section">
        <h4 class="wf-section__title">流转记录</h4>
        <Timeline>
          <Timeline.Item v-for="(operation, index) in detail.operations" :key="index">
            <strong>{{ ACTION_LABELS[operation.action] ?? operation.action }}</strong>
            <span class="wf-muted"> · {{ operation.nodeName || '流程' }} · {{ operation.operatorName || '-' }}</span>
            <div class="wf-muted">{{ formatTime(operation.createdAt) }}</div>
            <div v-if="operation.commentText" class="wf-comment">{{ operation.commentText }}</div>
          </Timeline.Item>
        </Timeline>
      </div>

      <div class="wf-section">
        <h4 class="wf-section__title">流程变量</h4>
        <pre class="wf-json">{{ variablesText }}</pre>
      </div>
    </template>

    <template #extra>
      <Button
        v-if="detail && detail.instance.status === 'RUNNING'"
        v-permission="'plugin:workflow:instance:withdraw'"
        danger
        @click="withdraw"
      >
        撤回
      </Button>
    </template>
  </Drawer>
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

.wf-section {
  margin-top: 16px;
}

.wf-section__title {
  margin: 0 0 8px;
  font-size: 13px;
  font-weight: 600;
}

.wf-comment {
  margin-top: 4px;
  padding: 6px 8px;
  border-radius: 6px;
  background: var(--shi-surface-2);
  font-size: 12px;
}

.wf-json {
  margin: 0;
  padding: 10px;
  border-radius: 8px;
  background: var(--shi-surface-2);
  font-size: 12px;
  overflow: auto;
  max-height: 220px;
}
</style>
