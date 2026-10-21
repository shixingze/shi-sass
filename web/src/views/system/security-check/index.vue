<script setup lang="ts">
import { api } from '@/api'
import type { CheckSeverity, CheckStatus, SecurityCheckItem, SecurityCheckReport } from '@/api'
import { Alert, Button, Space, Spin, Table, Tag } from 'ant-design-vue'
import { onMounted, ref } from 'vue'
import { formatTime } from '@/utils/format'
import TablePageLayout from '@/components/TablePageLayout.vue'
import { reportError } from '@/utils/report'

const report = ref<SecurityCheckReport | null>(null)
const loading = ref(false)

const columns = [
  { title: '状态', key: 'status', width: 80 },
  { title: '严重度', key: 'severity', width: 90 },
  { title: '检查项', dataIndex: 'title', key: 'title', width: 220 },
  { title: '现状', dataIndex: 'message', key: 'message' },
  { title: '整改建议', key: 'advice' },
]

const STATUS: Record<CheckStatus, { label: string; color: string }> = {
  PASS: { label: '通过', color: 'green' },
  WARN: { label: '警告', color: 'orange' },
  FAIL: { label: '失败', color: 'red' },
}
const SEVERITY: Record<CheckSeverity, string> = { LOW: '低', MEDIUM: '中', HIGH: '高', CRITICAL: '严重' }

async function run() {
  loading.value = true
  try {
    report.value = await api.security.check()
  } catch (error) {
    reportError(error)
  } finally {
    loading.value = false
  }
}

onMounted(run)
</script>

<template>
  <TablePageLayout>
    <template #actions>
      <Button type="primary" :loading="loading" data-testid="check-run" @click="run">重新体检</Button>
    </template>

    <template #extra>
      <span v-if="report" class="shi-muted" data-testid="check-meta">
        {{ formatTime(report.ranAt) }} · 耗时 {{ report.durationMs }} ms
      </span>
    </template>

    <div class="shi-check">
      <Spin :spinning="loading && !report">
        <template v-if="report">
          <Alert
            v-if="!report.production"
            type="info"
            show-icon
            class="shi-gap"
            message="当前不是生产环境(dev / test / local):HTTPS、数据库账号等检查项不作要求,上线前请在生产配置下重新体检"
            data-testid="check-nonprod"
          />
          <Space size="large" class="shi-gap" data-testid="check-summary">
            <Tag color="red">失败 {{ report.summary.failed }}</Tag>
            <Tag color="orange">警告 {{ report.summary.warned }}</Tag>
            <Tag color="green">通过 {{ report.summary.passed }}</Tag>
            <span class="shi-muted">共 {{ report.summary.total }} 项</span>
          </Space>

          <Table :columns="columns" :data-source="report.items" row-key="id" size="middle" :pagination="false" data-testid="check-table">
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'status'">
                <Tag :color="STATUS[(record as SecurityCheckItem).status].color">{{ STATUS[(record as SecurityCheckItem).status].label }}</Tag>
              </template>
              <template v-else-if="column.key === 'severity'">{{ SEVERITY[(record as SecurityCheckItem).severity] }}</template>
              <template v-else-if="column.key === 'advice'">
                <span v-if="record.advice">{{ record.advice }}</span>
                <span v-else class="shi-muted">-</span>
              </template>
            </template>
          </Table>
        </template>
      </Spin>
    </div>
  </TablePageLayout>
</template>

<style scoped>
/* 卡片内不再有表格头留白,这里补一点上间距 */
.shi-check {
  padding-top: 12px;
}
.shi-gap {
  margin-bottom: 16px;
}
.shi-muted {
  color: var(--shi-text-muted);
}
</style>
