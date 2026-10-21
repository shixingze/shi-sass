<script setup lang="ts">
import { api } from '@/api'
import type { JobMeta, JobResp } from '@/api'
import { ReloadOutlined } from '@ant-design/icons-vue'
import {
  Button, Form, Input, InputNumber, Modal, Popconfirm, Select, Space, Switch, Table, Tag, message,
} from 'ant-design-vue'
import { computed, onMounted, reactive, ref } from 'vue'
import AuditHistoryDrawer from '@/components/AuditHistoryDrawer.vue'
import JobLogDrawer from '@/components/JobLogDrawer.vue'
import TablePageLayout from '@/components/TablePageLayout.vue'
import { formatTime } from '@/utils/format'
import { reportError } from '@/utils/report'
import { tablePagination } from '@/utils/table'

/** 定时任务管理(平台专属)。任务只能选择代码里已注册的处理器,不能填写任意类名或方法。 */
const rows = ref<JobResp[]>([])
const total = ref(0)
const loading = ref(false)
const query = reactive<{ keyword: string; status?: number; page: number; size: number }>({
  keyword: '', status: undefined, page: 1, size: 10,
})
const meta = ref<JobMeta>({ timezone: 'UTC', handlers: [] })

const columns = [
  { title: '任务名称', dataIndex: 'name', key: 'name', ellipsis: true },
  { title: '处理器', dataIndex: 'handler', key: 'handler', width: 170, ellipsis: true },
  { title: 'cron', key: 'cronExpression', width: 140 },
  { title: '状态', key: 'status', width: 80 },
  { title: '最近执行', key: 'lastRun', width: 200 },
  { title: '下次执行', key: 'nextRunAt', width: 150 },
  { title: '操作', key: 'action', width: 250 },
]

async function load() {
  loading.value = true
  try {
    const result = await api.jobs.page({
      keyword: query.keyword.trim(), status: query.status, page: query.page, size: query.size,
    })
    rows.value = result.records
    total.value = result.total
  } catch (error) {
    reportError(error)
  } finally {
    loading.value = false
  }
}

async function loadMeta() {
  try {
    meta.value = await api.jobs.meta()
  } catch (error) {
    reportError(error)
  }
}

function reset() {
  query.keyword = ''
  query.status = undefined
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

// ------------------------------------------------------------------ 新增 / 编辑

const editing = ref<JobResp | null>(null)
const editOpen = ref(false)
const saving = ref(false)
const form = reactive({
  name: '', handler: undefined as string | undefined, params: '', cronExpression: '', lockAtMostSeconds: 300, remark: '',
})

const handlerDescription = computed(() => meta.value.handlers.find((h) => h.name === form.handler)?.description)

function openCreate() {
  editing.value = null
  Object.assign(form, { name: '', handler: undefined, params: '', cronExpression: '', lockAtMostSeconds: 300, remark: '' })
  editOpen.value = true
}

function openEdit(job: JobResp) {
  editing.value = job
  Object.assign(form, {
    name: job.name, handler: job.handler, params: job.params ?? '', cronExpression: job.cronExpression,
    lockAtMostSeconds: job.lockAtMostSeconds, remark: job.remark ?? '',
  })
  editOpen.value = true
}

async function save() {
  if (!form.name.trim() || !form.cronExpression.trim() || (!editing.value && !form.handler)) {
    message.warning('请填写任务名称、处理器和 cron 表达式')
    return
  }
  saving.value = true
  try {
    if (editing.value) {
      await api.jobs.update(editing.value.id, {
        name: form.name.trim(),
        params: form.params.trim(),
        cronExpression: form.cronExpression.trim(),
        lockAtMostSeconds: form.lockAtMostSeconds,
        remark: form.remark.trim() || undefined,
      })
    } else {
      await api.jobs.create({
        name: form.name.trim(),
        handler: form.handler!,
        params: form.params.trim() || undefined,
        cronExpression: form.cronExpression.trim(),
        lockAtMostSeconds: form.lockAtMostSeconds,
        remark: form.remark.trim() || undefined,
      })
    }
    editOpen.value = false
    message.success('已保存,最迟 30 秒内在所有节点生效')
    await load()
  } catch (error) {
    reportError(error)
  } finally {
    saving.value = false
  }
}

// ------------------------------------------------------------------ 启停 / 执行 / 删除

async function toggle(job: JobResp, enabled: boolean) {
  try {
    await api.jobs.setStatus(job.id, enabled ? 0 : 1)
    message.success(enabled ? '已启用' : '已停用')
  } catch (error) {
    reportError(error)
  } finally {
    await load()
  }
}

async function runNow(job: JobResp) {
  try {
    await api.jobs.run(job.id)
    message.success('已触发,稍后在执行日志里查看结果')
    window.setTimeout(() => void load(), 1500)
  } catch (error) {
    reportError(error)
  }
}

async function remove(job: JobResp) {
  try {
    await api.jobs.remove(job.id)
    message.success('已删除')
    await load()
  } catch (error) {
    reportError(error)
  }
}

// ------------------------------------------------------------------ 抽屉

const logJob = ref<JobResp | null>(null)
const logOpen = ref(false)
const history = ref<JobResp | null>(null)

function openLogs(job: JobResp | null) {
  logJob.value = job
  logOpen.value = true
}

const LAST_STATUS: Record<number, { text: string; color: string }> = {
  1: { text: '成功', color: 'success' },
  2: { text: '失败', color: 'error' },
}

function duration(ms: number | null): string {
  if (ms === null || ms === undefined) return ''
  return ms < 1000 ? `${ms} ms` : `${(ms / 1000).toFixed(1)} s`
}

onMounted(() => {
  void load()
  void loadMeta()
})
</script>

<template>
  <TablePageLayout>
    <template #search>
      <Form :model="query" layout="inline" @finish="search">
        <Form.Item label="关键字">
          <Input v-model:value="query.keyword" placeholder="任务名称 / 处理器" allow-clear :maxlength="100" />
        </Form.Item>
        <Form.Item label="状态">
          <Select
            v-model:value="query.status"
            allow-clear
            placeholder="全部"
            style="width: 100px"
            :options="[{ value: 0, label: '启用' }, { value: 1, label: '停用' }]"
          />
        </Form.Item>
        <Form.Item>
          <Space :size="8">
            <Button type="primary" html-type="submit" data-testid="job-search">查询</Button>
            <Button @click="reset">重置</Button>
          </Space>
        </Form.Item>
      </Form>
    </template>

    <template #actions>
      <Button v-permission="'system:job:create'" type="primary" data-testid="job-create" @click="openCreate">新增任务</Button>
      <Button v-permission="'system:job:log'" data-testid="job-all-logs" @click="openLogs(null)">全部执行日志</Button>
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
        <template v-if="column.key === 'name'">
          {{ record.name }} <Tag v-if="record.builtin === 1" color="blue">内置</Tag>
        </template>
        <template v-else-if="column.key === 'cronExpression'">
          <code>{{ record.cronExpression }}</code>
        </template>
        <template v-else-if="column.key === 'status'">
          <Switch
            v-permission="'system:job:status'"
            size="small"
            :checked="record.status === 0"
            data-testid="job-status"
            @change="(v: boolean | string | number) => toggle(record as JobResp, !!v)"
          />
        </template>
        <template v-else-if="column.key === 'lastRun'">
          <template v-if="record.lastRunAt">
            <Tag :color="LAST_STATUS[record.lastStatus]?.color">{{ LAST_STATUS[record.lastStatus]?.text ?? '-' }}</Tag>
            {{ formatTime(record.lastRunAt) }}
            <span class="shi-job-muted">{{ duration(record.lastDurationMs) }}</span>
          </template>
          <span v-else class="shi-job-muted">从未执行</span>
        </template>
        <template v-else-if="column.key === 'nextRunAt'">{{ record.status === 0 ? formatTime(record.nextRunAt) : '-' }}</template>
        <template v-else-if="column.key === 'action'">
          <Space :size="8">
            <Popconfirm title="立即执行一次该任务?" @confirm="runNow(record as JobResp)">
              <a v-permission="'system:job:run'" data-testid="job-run">执行</a>
            </Popconfirm>
            <a v-permission="'system:job:update'" data-testid="job-edit" @click="openEdit(record as JobResp)">编辑</a>
            <a v-permission="'system:job:log'" data-testid="job-logs" @click="openLogs(record as JobResp)">日志</a>
            <a v-permission="'audit:history:view'" @click="history = record as JobResp">变更历史</a>
            <Popconfirm v-if="record.builtin !== 1" title="确认删除该任务?" @confirm="remove(record as JobResp)">
              <a v-permission="'system:job:delete'" class="shi-danger" data-testid="job-delete">删除</a>
            </Popconfirm>
          </Space>
        </template>
      </template>
    </Table>
  </TablePageLayout>

  <Modal v-model:open="editOpen" :title="editing ? '编辑任务' : '新增任务'" :confirm-loading="saving" @ok="save">
    <Form :model="form" layout="vertical">
      <Form.Item label="任务名称" required>
        <Input v-model:value="form.name" placeholder="任务名称" :maxlength="100" data-testid="job-name" />
      </Form.Item>
      <Form.Item label="处理器" required :extra="editing ? '创建后不可修改' : handlerDescription">
        <Select
          v-model:value="form.handler"
          :disabled="!!editing"
          placeholder="选择已注册的处理器"
          data-testid="job-handler"
          :options="meta.handlers.map((h) => ({ value: h.name, label: h.name }))"
        />
      </Form.Item>
      <Form.Item label="cron 表达式" required :extra="`6 位:秒 分 时 日 月 周,按 ${meta.timezone} 时区解释。例如 0 0 3 * * * 表示每天 3 点`">
        <Input v-model:value="form.cronExpression" placeholder="0 0 3 * * *" :maxlength="64" data-testid="job-cron" />
      </Form.Item>
      <Form.Item label="任务参数" extra="由处理器解释,留空表示使用默认值">
        <Input.TextArea v-model:value="form.params" :rows="2" :maxlength="1000" data-testid="job-params" />
      </Form.Item>
      <Form.Item label="锁最长持有(秒)" extra="须大于任务最长正常耗时;节点宕机时,锁最迟在此时间后释放">
        <InputNumber v-model:value="form.lockAtMostSeconds" :min="10" :max="3600" />
      </Form.Item>
      <Form.Item label="备注"><Input v-model:value="form.remark" placeholder="备注" :maxlength="255" /></Form.Item>
    </Form>
  </Modal>

  <JobLogDrawer
    v-model:open="logOpen"
    :job-id="logJob?.id"
    :title="logJob ? `执行日志:${logJob.name}` : '全部执行日志'"
  />

  <AuditHistoryDrawer
    :open="!!history"
    biz-type="job"
    :biz-id="history?.id ?? ''"
    :title="`变更历史:${history?.name ?? ''}`"
    @update:open="history = null"
  />
</template>

<style scoped>
.shi-danger {
  color: #ff4d4f;
}
.shi-job-muted {
  color: rgba(0, 0, 0, 0.45);
}
</style>
