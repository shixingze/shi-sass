<script setup lang="ts">
import type { FieldChange } from '@/api'
import { Table, Tag } from 'ant-design-vue'

defineProps<{ changes: FieldChange[] }>()

const columns = [
  { title: '字段', key: 'label', width: 150 },
  { title: '原值', key: 'old' },
  { title: '新值', key: 'new' },
]

function show(value: FieldChange['old']): string {
  return value === null || value === undefined ? '' : String(value)
}
</script>

<template>
  <Table :columns="columns" :data-source="changes" row-key="field" size="small" :pagination="false" data-testid="changes-table">
    <template #bodyCell="{ column, record }">
      <template v-if="column.key === 'label'">
        {{ record.label }}
        <Tag v-if="record.level === 'CONFIDENTIAL'" color="gold">脱敏</Tag>
      </template>
      <template v-else-if="record.level === 'RESTRICTED'">
        <!-- 敏感字段只记录"已变更",从不记录值:两列合并成一个提示 -->
        <Tag v-if="column.key === 'old'" color="red" data-testid="change-restricted">已变更(敏感字段,不记录值)</Tag>
      </template>
      <template v-else-if="column.key === 'old'">
        <span v-if="show(record.old) === ''" class="shi-empty">空</span>
        <span v-else>{{ show(record.old) }}</span>
      </template>
      <template v-else>
        <span v-if="show(record.new) === ''" class="shi-empty">空</span>
        <span v-else>{{ show(record.new) }}</span>
      </template>
    </template>
  </Table>
</template>

<style scoped>
.shi-empty {
  color: var(--shi-text-muted);
}
</style>
