<script setup lang="ts">
import { api } from '@/api'
import type { JobLogResp } from '@/api'
import { ReloadOutlined } from '@ant-design/icons-vue'
import { Button, Drawer, Select, Table, Tag } from 'ant-design-vue'
import { reactive, ref, watch } from 'vue'
import { formatTime } from '@/utils/format'
import { reportError } from '@/utils/report'
import { tablePagination } from '@/utils/table'

/**
 * 定时任务的执行日志抽屉:传 job-id 只看这个任务,不传看全部任务。
 * 需要权限 system:job:log(服务端校验;调用方应只在有权限时提供入口)。
 */
const props = defineProps<{ open: boolean; jobId?: string; title?: string }>()
const emit = defineEmits<{ (e: 'update:open', value: boolean): void }>()

const rows = ref<JobLogResp[]>([])
const total = ref(0)
const loading = ref(false)
const query = reactive<{ status?: number; page: number; size: number }>({ status: undefined, page: 1, size: 10 })
// 抽屉快速切换时,只接受最后一次请求的结果
let token = 0

const columns = [
  { title: '开始时间', key: 'startedAt', width: 150 },
  { title: '任务', dataIndex: 'jobName', key: 'jobName', ellipsis: true },
  { title: '触发', key: 'triggerType', width: 70 },
  { title: '结果', key: 'status', width: 80 },
  { title: '耗时', key: 'durationMs', width: 90 },
  { title: '节点', dataIndex: 'node', key: 'node', width: 120, ellipsis: true },
  { title: '信息', dataIndex: 'message', key: 'message', ellipsis: true },
]

const STATUS: Record<number, { text: string; color: string }> = {
  0: { text: '运行中', color: 'processing' },
  1: { text: '成功', color: 'success' },
  2: { text: '失败', color: 'error' },
}

function duration(ms: number | null): string {
  if (ms === null || ms === undefined) return '-'
  return ms < 1000 ? `${ms} ms` : `${(ms / 1000).toFixed(1)} s`
}

async function load() {
  if (!props.open) return
  const mine = ++token
  loading.value = true
  try {
    const result = await api.jobs.logs({ jobId: props.jobId, status: query.status, page: query.page, size: query.size })
    if (mine !== token) return
    rows.value = result.records
    total.value = result.total
  } catch (error) {
    if (mine === token) reportError(error)
  } finally {
    if (mine === token) loading.value = false
  }
}

watch(
  () => [props.open, props.jobId] as const,
  () => {
    query.page = 1
    query.status = undefined
    rows.value = []
    total.value = 0
    void load()
  },
)

function search() {
  query.page = 1
  void load()
}

function onTableChange(pagination: { current?: number; pageSize?: number }) {
  query.page = pagination.current ?? 1
  query.size = pagination.pageSize ?? query.size
  void load()
}
</script>

<template>
  <Drawer :open="open" :title="title ?? '执行日志'" :width="860" @close="emit('update:open', false)">
    <div class="shi-job-log-bar">
      <Select
        v-model:value="query.status"
        allow-clear
        placeholder="全部结果"
        style="width: 120px"
        data-testid="job-log-status"
        :options="[{ value: 0, label: '运行中' }, { value: 1, label: '成功' }, { value: 2, label: '失败' }]"
        @change="search"
      />
      <Button type="text" title="刷新" :loading="loading" data-testid="job-log-reload" @click="load">
        <template #icon><ReloadOutlined /></template>
      </Button>
    </div>
    <Table
      :columns="columns"
      :data-source="rows"
      :loading="loading"
      row-key="id"
      size="small"
      data-testid="job-log-table"
      :pagination="tablePagination(query, total)"
      @change="onTableChange"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'startedAt'">{{ formatTime(record.startedAt) }}</template>
        <template v-else-if="column.key === 'triggerType'">{{ record.triggerType === 2 ? '手动' : '定时' }}</template>
        <template v-else-if="column.key === 'status'">
          <Tag :color="STATUS[record.status]?.color">{{ STATUS[record.status]?.text ?? record.status }}</Tag>
        </template>
        <template v-else-if="column.key === 'durationMs'">{{ duration(record.durationMs) }}</template>
        <template v-else-if="column.key === 'message'">
          <span :title="record.message ?? undefined">{{ record.message ?? '-' }}</span>
        </template>
      </template>
    </Table>
  </Drawer>
</template>

<style scoped>
.shi-job-log-bar {
  display: flex;
  justify-content: space-between;
  margin-bottom: 12px;
}
</style>
