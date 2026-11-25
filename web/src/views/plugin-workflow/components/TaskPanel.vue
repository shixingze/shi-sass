<script setup lang="ts">
/**
 * 业务详情页可嵌入的流程面板。
 *
 * 任何业务页面只要 `<TaskPanel biz-type="leave" :biz-id="row.id" />` 就能在详情里看到流程进度、
 * 直接通过/驳回当前节点,再顺手看审批记录——不需要跳去"流程中心"。
 * 这不是给工作流自己用的组件,而是给业务模块用的公共件。
 */
import { computed, onMounted, ref, watch } from 'vue'
import { Button, Empty, Input, Modal, Result, Space, Spin, Tag, Timeline, message } from 'ant-design-vue'
import { api, ApiError } from '@/api'
import type { WorkflowInstanceDetail, WorkflowTask } from '@/api'
import { formatTime } from '@/utils/format'
import { reportError } from '@/utils/report'
import FlowViewer from './FlowViewer.vue'
import { parseFlow, INSTANCE_STATUS_LABELS, INSTANCE_STATUS_COLORS, ACTION_LABELS } from '../flow'

const props = defineProps<{
  bizType: string
  bizId: string
}>()

const emit = defineEmits<{ (event: 'changed'): void }>()

const loading = ref(false)
const detail = ref<WorkflowInstanceDetail | null>(null)
const missing = ref(false)

const flow = computed(() => (detail.value ? parseFlow(detail.value.flowJson) : null))

const pendingTasks = computed(() => (detail.value?.tasks ?? []).filter((task) => task.status === 'PENDING'))

const applying = ref<WorkflowTask | null>(null)
const outcome = ref<'APPROVE' | 'REJECT'>('APPROVE')
const comment = ref('')
const submitting = ref(false)

async function load() {
  if (!props.bizId) return
  loading.value = true
  try {
    detail.value = await api.workflow.instances.byBiz(props.bizType, props.bizId)
    missing.value = false
  } catch (error) {
    if (error instanceof ApiError && error.code === 1001) {
      detail.value = null
      missing.value = true
      return
    }
    reportError(error)
  } finally {
    loading.value = false
  }
}

function openApply(task: WorkflowTask, kind: 'APPROVE' | 'REJECT') {
  applying.value = task
  outcome.value = kind
  comment.value = ''
}

/** Modal 的 open 是布尔派生值,不能直接 v-model,这里手动回收。 */
function onApplyOpen(open: unknown) {
  if (!open) applying.value = null
}

async function submit() {
  if (!applying.value) return
  submitting.value = true
  try {
    await api.workflow.tasks.complete(applying.value.id, {
      outcome: outcome.value,
      comment: comment.value.trim() || undefined,
    })
    message.success(outcome.value === 'APPROVE' ? '已通过' : '已驳回')
    applying.value = null
    await load()
    emit('changed')
  } catch (error) {
    reportError(error)
  } finally {
    submitting.value = false
  }
}

onMounted(load)
watch(() => [props.bizType, props.bizId], load)

defineExpose({ refresh: load })
</script>

<template>
  <Spin :spinning="loading">
    <Result v-if="missing" status="info" title="这张单据还没有流程" sub-title="发起流程后,这里会出现审批进度与待办" />

    <div v-else-if="detail && flow" class="wf-panel">
      <header class="wf-panel__head">
        <Space :size="8" wrap>
          <Tag :color="INSTANCE_STATUS_COLORS[detail.instance.status]">
            {{ INSTANCE_STATUS_LABELS[detail.instance.status] ?? detail.instance.status }}
          </Tag>
          <span class="wf-panel__title">{{ detail.instance.defName }}</span>
          <span class="wf-panel__meta">v{{ detail.instance.defVersion }}</span>
          <span class="wf-panel__meta">发起人 {{ detail.instance.starterName || '-' }}</span>
          <span class="wf-panel__meta">{{ formatTime(detail.instance.startedAt) }}</span>
        </Space>
        <Space :size="6">
          <span class="wf-panel__meta">当前节点</span>
          <Tag color="blue">{{ detail.instance.currentNodes || '已结束' }}</Tag>
        </Space>
      </header>

      <FlowViewer :flow="flow" :node-states="detail.nodeStates" :tasks="detail.tasks" />

      <section v-if="pendingTasks.length" class="wf-panel__block">
        <h4 class="wf-panel__subtitle">我的待办</h4>
        <div v-for="task in pendingTasks" :key="task.id" class="wf-panel__task">
          <div>
            <div class="wf-panel__task-name">{{ task.taskName }}</div>
            <div class="wf-panel__meta">
              节点 {{ task.nodeName }} · 办理人 {{ task.assigneeName || '候选人池' }}
              <span v-if="task.dueAt"> · 期望 {{ formatTime(task.dueAt) }} 前完成</span>
            </div>
          </div>
          <Space :size="8">
            <Button size="small" type="primary" @click="openApply(task, 'APPROVE')">通过</Button>
            <Button size="small" danger @click="openApply(task, 'REJECT')">驳回</Button>
          </Space>
        </div>
      </section>

      <section class="wf-panel__block">
        <h4 class="wf-panel__subtitle">流转记录</h4>
        <Timeline v-if="detail.operations.length" class="wf-panel__timeline">
          <Timeline.Item v-for="(operation, index) in detail.operations" :key="index">
            <span class="wf-panel__op">{{ ACTION_LABELS[operation.action] ?? operation.action }}</span>
            <span class="wf-panel__meta"> · {{ operation.nodeName || '流程' }} · {{ operation.operatorName || '-' }}</span>
            <div class="wf-panel__meta">{{ formatTime(operation.createdAt) }}</div>
            <div v-if="operation.commentText" class="wf-panel__comment">{{ operation.commentText }}</div>
          </Timeline.Item>
        </Timeline>
        <Empty v-else description="暂无流转记录" />
      </section>
    </div>

    <Modal
      :open="Boolean(applying)"
      :title="outcome === 'APPROVE' ? '通过审核' : '驳回申请'"
      :confirm-loading="submitting"
      :ok-text="outcome === 'APPROVE' ? '确认通过' : '确认驳回'"
      @update:open="onApplyOpen"
      @ok="submit"
    >
      <p class="wf-panel__meta">节点:{{ applying?.nodeName }}</p>
      <Input.TextArea v-model:value="comment" :rows="3" :maxlength="500" placeholder="填写审批意见(可选)" />
    </Modal>
  </Spin>
</template>

<style scoped>
.wf-panel {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.wf-panel__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  padding: 10px 12px;
  border: 1px solid var(--shi-border);
  border-radius: 8px;
  background: var(--shi-surface);
}

.wf-panel__title {
  font-weight: 600;
}

.wf-panel__meta {
  color: var(--shi-text-muted);
  font-size: 12px;
}

.wf-panel__block {
  padding: 12px;
  border: 1px solid var(--shi-border);
  border-radius: 8px;
  background: var(--shi-surface);
}

.wf-panel__subtitle {
  margin: 0 0 10px;
  font-size: 13px;
  font-weight: 600;
}

.wf-panel__task {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 12px;
  border: 1px dashed var(--shi-divider-strong);
  border-radius: 8px;
  margin-bottom: 8px;
}

.wf-panel__task-name {
  font-size: 13px;
  font-weight: 500;
}

.wf-panel__op {
  font-weight: 500;
}

.wf-panel__comment {
  margin-top: 4px;
  padding: 6px 8px;
  background: var(--shi-surface-2);
  border-radius: 6px;
  font-size: 12px;
  color: var(--shi-text-secondary);
}
</style>
