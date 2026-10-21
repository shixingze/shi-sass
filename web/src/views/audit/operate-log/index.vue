<script setup lang="ts">
import { api } from '@/api'
import type { AuditLogResp } from '@/api'
import { Button, DatePicker, Descriptions, Drawer, Form, Input, Select, Space, Table, Tag } from 'ant-design-vue'
import { ReloadOutlined } from '@ant-design/icons-vue'
import { onMounted, reactive, ref } from 'vue'
import ChangesTable from '@/components/ChangesTable.vue'
import { OP_TYPE_LABELS, formatTime, toInstant } from '@/utils/format'
import TablePageLayout from '@/components/TablePageLayout.vue'
import { reportError } from '@/utils/report'
import { tablePagination } from '@/utils/table'

const rows = ref<AuditLogResp[]>([])
const total = ref(0)
const loading = ref(false)
const query = reactive({
  username: '',
  module: '',
  action: '',
  opType: undefined as number | undefined,
  result: undefined as 'ok' | 'fail' | undefined,
  range: undefined as [string, string] | undefined,
  page: 1,
  size: 20,
})

const columns = [
  { title: '时间', key: 'createdAt', width: 150 },
  { title: '操作者', key: 'username', width: 120 },
  { title: '模块', dataIndex: 'module', key: 'module', width: 110 },
  { title: '操作', dataIndex: 'action', key: 'action' },
  { title: '类型', key: 'opType', width: 70 },
  { title: '对象', key: 'biz', width: 150, ellipsis: true },
  { title: '结果', key: 'result', width: 90 },
  { title: '耗时', key: 'duration', width: 80 },
  { title: '', key: 'detail', width: 60 },
]

const opTypeOptions = Object.entries(OP_TYPE_LABELS).map(([value, label]) => ({ value: Number(value), label }))
const resultOptions = [
  { value: 'ok', label: '成功' },
  { value: 'fail', label: '失败' },
]

async function load() {
  loading.value = true
  try {
    const result = await api.audit.operateLogs({
      username: query.username.trim(),
      module: query.module.trim(),
      action: query.action.trim(),
      opType: query.opType,
      success: query.result === undefined ? undefined : query.result === 'ok',
      from: toInstant(query.range?.[0]),
      to: toInstant(query.range?.[1]),
      page: query.page,
      size: query.size,
    })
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
  query.username = ''
  query.module = ''
  query.action = ''
  query.opType = undefined
  query.result = undefined
  query.range = undefined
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

const detail = ref<AuditLogResp | null>(null)

onMounted(load)
</script>

<template>
  <TablePageLayout>
    <template #search>
      <Form :model="query" layout="inline" @finish="search">
        <Form.Item label="操作者"><Input v-model:value="query.username" allow-clear :maxlength="64" /></Form.Item>
        <Form.Item label="模块"><Input v-model:value="query.module" allow-clear :maxlength="64" /></Form.Item>
        <Form.Item label="操作"><Input v-model:value="query.action" allow-clear :maxlength="128" /></Form.Item>
        <Form.Item label="类型">
          <Select v-model:value="query.opType" :options="opTypeOptions" allow-clear style="width: 100px" placeholder="全部" />
        </Form.Item>
        <Form.Item label="结果">
          <Select v-model:value="query.result" :options="resultOptions" allow-clear style="width: 100px" placeholder="全部" />
        </Form.Item>
        <Form.Item label="时间">
          <DatePicker.RangePicker v-model:value="query.range" show-time value-format="YYYY-MM-DDTHH:mm:ss" />
        </Form.Item>
        <Form.Item>
          <Space :size="8">
            <Button type="primary" html-type="submit" data-testid="log-search">查询</Button>
            <Button @click="reset">重置</Button>
          </Space>
        </Form.Item>
      </Form>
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
      data-testid="operate-log-table"
      :pagination="tablePagination(query, total)"
      @change="onTableChange"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'createdAt'">{{ formatTime(record.createdAt) }}</template>
        <template v-else-if="column.key === 'username'">{{ record.username ?? '系统' }}</template>
        <template v-else-if="column.key === 'opType'">{{ OP_TYPE_LABELS[record.opType] ?? '其他' }}</template>
        <template v-else-if="column.key === 'biz'">{{ record.bizType ? `${record.bizType}:${record.bizId ?? ''}` : '-' }}</template>
        <template v-else-if="column.key === 'result'">
          <Tag v-if="record.resultCode === 0" color="green">成功</Tag>
          <Tag v-else color="red">失败 {{ record.resultCode }}</Tag>
        </template>
        <template v-else-if="column.key === 'duration'">{{ record.durationMs ?? '-' }} ms</template>
        <template v-else-if="column.key === 'detail'">
          <a data-testid="log-detail" @click="detail = record as AuditLogResp">详情</a>
        </template>
      </template>
    </Table>
  </TablePageLayout>

  <Drawer :open="!!detail" title="操作详情" :width="680" @close="detail = null">
    <template v-if="detail">
      <Descriptions :column="2" size="small" bordered>
        <Descriptions.Item label="操作">{{ detail.module }} / {{ detail.action }}</Descriptions.Item>
        <Descriptions.Item label="结果">
          {{ detail.resultCode === 0 ? '成功' : `失败(${detail.resultCode})` }}
        </Descriptions.Item>
        <Descriptions.Item label="操作者">{{ detail.username ?? '系统' }}</Descriptions.Item>
        <Descriptions.Item label="时间">{{ formatTime(detail.createdAt) }}</Descriptions.Item>
        <Descriptions.Item label="对象">{{ detail.bizType ? `${detail.bizType}:${detail.bizId ?? ''}` : '-' }}</Descriptions.Item>
        <Descriptions.Item label="耗时">{{ detail.durationMs ?? '-' }} ms</Descriptions.Item>
        <Descriptions.Item label="请求" :span="2">{{ detail.httpMethod }} {{ detail.requestUri }}</Descriptions.Item>
        <Descriptions.Item label="IP">{{ detail.clientIp ?? '-' }}</Descriptions.Item>
        <Descriptions.Item label="链路ID">{{ detail.traceId ?? '-' }}</Descriptions.Item>
        <Descriptions.Item v-if="detail.errorMessage" label="错误信息" :span="2">{{ detail.errorMessage }}</Descriptions.Item>
        <Descriptions.Item v-if="detail.requestParams" label="请求参数" :span="2">
          {{ JSON.stringify(detail.requestParams) }}
        </Descriptions.Item>
        <Descriptions.Item label="User-Agent" :span="2">{{ detail.userAgent ?? '-' }}</Descriptions.Item>
      </Descriptions>
      <h4 class="shi-section">字段变更</h4>
      <ChangesTable v-if="detail.changes.length > 0" :changes="detail.changes" />
      <p v-else class="shi-none">本次操作没有字段变更记录</p>
    </template>
  </Drawer>
</template>

<style scoped>
.shi-section {
  margin: 16px 0 8px;
}
.shi-none {
  color: var(--shi-text-muted);
}
</style>
