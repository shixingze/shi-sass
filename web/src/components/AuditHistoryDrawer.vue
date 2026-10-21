<script setup lang="ts">
import { api } from '@/api'
import type { AuditLogResp } from '@/api'
import { Drawer, Empty, Pagination, Spin, Timeline } from 'ant-design-vue'
import { ref, watch } from 'vue'
import ChangesTable from '@/components/ChangesTable.vue'
import { formatTime } from '@/utils/format'
import { reportError } from '@/utils/report'

/**
 * 业务对象的变更历史抽屉:谁、何时、把哪个字段从什么改成什么。
 * 任何详情页放置 `<AuditHistoryDrawer v-model:open="open" biz-type="user" :biz-id="id" />` 即可。
 * 需要权限 audit:history:view(服务端校验;调用方应只在有权限时提供入口)。
 */
const props = defineProps<{ open: boolean; bizType: string; bizId: string; title?: string }>()
const emit = defineEmits<{ (e: 'update:open', value: boolean): void }>()

const records = ref<AuditLogResp[]>([])
const total = ref(0)
const page = ref(1)
const size = 10
const loading = ref(false)
// 抽屉快速切换对象时,只接受最后一次请求的结果
let token = 0

async function load() {
  if (!props.open || !props.bizId) return
  const mine = ++token
  loading.value = true
  try {
    const result = await api.audit.history(props.bizType, props.bizId, page.value, size)
    if (mine !== token) return
    records.value = result.records
    total.value = result.total
  } catch (error) {
    if (mine === token) reportError(error)
  } finally {
    if (mine === token) loading.value = false
  }
}

watch(
  () => [props.open, props.bizType, props.bizId] as const,
  () => {
    page.value = 1
    records.value = []
    total.value = 0
    void load()
  },
)

function onPage(next: number) {
  page.value = next
  void load()
}
</script>

<template>
  <Drawer :open="open" :title="title ?? '变更历史'" :width="640" @close="emit('update:open', false)">
    <Spin :spinning="loading">
      <Empty v-if="!loading && records.length === 0" description="暂无变更记录" data-testid="history-empty" />
      <Timeline v-else data-testid="history-list">
        <Timeline.Item v-for="item in records" :key="item.id">
          <p class="shi-history-head">
            <strong>{{ item.action }}</strong>
            <span>{{ item.username ?? '系统' }} · {{ formatTime(item.createdAt) }}</span>
          </p>
          <ChangesTable :changes="item.changes" />
        </Timeline.Item>
      </Timeline>
    </Spin>
    <Pagination
      v-if="total > size"
      :current="page"
      :page-size="size"
      :total="total"
      size="small"
      :show-size-changer="false"
      @change="onPage"
    />
  </Drawer>
</template>

<style scoped>
.shi-history-head {
  display: flex;
  justify-content: space-between;
  margin-bottom: 8px;
}
.shi-history-head span {
  color: var(--shi-text-muted);
}
</style>
