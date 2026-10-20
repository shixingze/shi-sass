<script setup lang="ts">
import { api, ApiError, type DeptResp } from '@/api'
import { Button, Form, Input, Popconfirm, Select, Space, Table, message } from 'ant-design-vue'
import { computed, onMounted, reactive, ref } from 'vue'


const rows = ref<DeptResp[]>([])
const loading = ref(false)
const form = reactive({ parentId: '0', name: '' })

const columns = [
  { title: '名称', dataIndex: 'name', key: 'name' },
  { title: '排序', dataIndex: 'sort', key: 'sort', width: 90 },
  { title: '状态', dataIndex: 'status', key: 'status', width: 90 },
  { title: '操作', key: 'action', width: 120 },
]

const parentOptions = computed(() => [
  { value: '0', label: '顶级部门' },
  ...rows.value.map((d) => ({ value: d.id, label: d.name })),
])

function report(error: unknown) {
  if (error instanceof ApiError) {
    message.error(`${error.message}${error.traceId ? `(${error.traceId})` : ''}`)
  } else {
    message.error('请求失败')
  }
}

async function load() {
  loading.value = true
  try {
    rows.value = await api.depts.list()
  } catch (error) {
    report(error)
  } finally {
    loading.value = false
  }
}

async function create() {
  if (!form.name.trim()) {
    message.warning('请输入部门名称')
    return
  }
  try {
    await api.depts.create({ parentId: form.parentId, name: form.name.trim() })
    form.name = ''
    await load()
  } catch (error) {
    report(error)
  }
}

async function remove(id: string) {
  try {
    await api.depts.remove(id)
    await load()
  } catch (error) {
    report(error)
  }
}

onMounted(load)
</script>

<template>
  <Form v-permission="'system:dept:create'" :model="form" layout="inline" class="shi-dept-form" @finish="create">
    <Form.Item label="上级">
      <Select v-model:value="form.parentId" :options="parentOptions" style="width: 200px" />
    </Form.Item>
    <Form.Item label="名称">
      <Input v-model:value="form.name" placeholder="部门名称" :maxlength="64" />
    </Form.Item>
    <Form.Item>
      <Button type="primary" html-type="submit" data-testid="create-dept">新增</Button>
    </Form.Item>
  </Form>

  <Table
    class="shi-dept-table"
    :columns="columns"
    :data-source="rows"
    :loading="loading"
    row-key="id"
    :pagination="false"
    size="middle"
  >
    <template #bodyCell="{ column, record }">
      <template v-if="column.key === 'status'">{{ record.status === 0 ? '启用' : '停用' }}</template>
      <template v-else-if="column.key === 'action'">
        <Space v-permission="'system:dept:delete'">
          <Popconfirm title="确认删除该部门?" @confirm="remove(record.id)">
            <a>删除</a>
          </Popconfirm>
        </Space>
      </template>
    </template>
  </Table>
</template>

<style scoped>
.shi-dept-form {
  margin-bottom: 16px;
}
</style>
