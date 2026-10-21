<script setup lang="ts">
import { api } from '@/api'
import type { LoginLogResp } from '@/api'
import { Button, DatePicker, Form, Input, Select, Space, Table, Tag } from 'ant-design-vue'
import { ReloadOutlined } from '@ant-design/icons-vue'
import { onMounted, reactive, ref } from 'vue'
import { formatTime, toInstant } from '@/utils/format'
import TablePageLayout from '@/components/TablePageLayout.vue'
import { reportError } from '@/utils/report'
import { tablePagination } from '@/utils/table'

const rows = ref<LoginLogResp[]>([])
const total = ref(0)
const loading = ref(false)
const query = reactive({
  username: '',
  clientIp: '',
  result: undefined as 'ok' | 'fail' | undefined,
  range: undefined as [string, string] | undefined,
  page: 1,
  size: 20,
})

const columns = [
  { title: '时间', key: 'createdAt', width: 150 },
  { title: '用户名', dataIndex: 'username', key: 'username' },
  { title: '结果', key: 'success', width: 130 },
  { title: 'IP', dataIndex: 'clientIp', key: 'clientIp', width: 140 },
  { title: '浏览器', dataIndex: 'userAgent', key: 'userAgent', ellipsis: true },
  { title: '链路ID', dataIndex: 'traceId', key: 'traceId', width: 150, ellipsis: true },
]

const resultOptions = [
  { value: 'ok', label: '成功' },
  { value: 'fail', label: '失败' },
]

/** 失败原因编码 → 人话;未知编码原样显示。 */
const FAIL_REASONS: Record<string, string> = {
  BAD_CREDENTIALS: '用户名或密码错误',
  DISABLED: '账号已停用',
  LOCKED: '账号已锁定',
  TENANT_DISABLED: '租户已停用或过期',
  TENANT_NOT_FOUND: '租户不存在',
  RATE_LIMITED: '请求过于频繁',
}

async function load() {
  loading.value = true
  try {
    const result = await api.audit.loginLogs({
      username: query.username.trim(),
      clientIp: query.clientIp.trim(),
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
  query.clientIp = ''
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

onMounted(load)
</script>

<template>
  <TablePageLayout>
    <template #search>
      <Form :model="query" layout="inline" @finish="search">
        <Form.Item label="用户名"><Input v-model:value="query.username" allow-clear :maxlength="64" /></Form.Item>
        <Form.Item label="IP"><Input v-model:value="query.clientIp" allow-clear :maxlength="45" /></Form.Item>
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
      data-testid="login-log-table"
      :pagination="tablePagination(query, total)"
      @change="onTableChange"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'createdAt'">{{ formatTime(record.createdAt) }}</template>
        <template v-else-if="column.key === 'success'">
          <Tag v-if="record.success" color="green">成功</Tag>
          <Tag v-else color="red">{{ FAIL_REASONS[record.failReason ?? ''] ?? record.failReason ?? '失败' }}</Tag>
        </template>
      </template>
    </Table>
  </TablePageLayout>
</template>

<style scoped>
</style>
