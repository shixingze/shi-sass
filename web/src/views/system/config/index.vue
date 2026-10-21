<script setup lang="ts">
import { api } from '@/api'
import type { ConfigResp } from '@/api'
import { Button, Checkbox, Form, Input, Modal, Popconfirm, Space, Table, Tag, message } from 'ant-design-vue'
import { onMounted, reactive, ref } from 'vue'
import { formatTime } from '@/utils/format'
import TablePageLayout from '@/components/TablePageLayout.vue'
import { reportError } from '@/utils/report'
import { tablePagination } from '@/utils/table'

const MASK = '******'

const rows = ref<ConfigResp[]>([])
const total = ref(0)
const loading = ref(false)
const query = reactive({ keyword: '', page: 1, size: 10 })

const columns = [
  { title: '参数键', dataIndex: 'configKey', key: 'configKey' },
  { title: '名称', dataIndex: 'name', key: 'name' },
  { title: '参数值', key: 'configValue', ellipsis: true },
  { title: '更新时间', key: 'updatedAt', width: 150 },
  { title: '操作', key: 'action', width: 130 },
]

async function load() {
  loading.value = true
  try {
    const result = await api.configs.page({ keyword: query.keyword.trim(), page: query.page, size: query.size })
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
  query.keyword = ''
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

const editing = ref<ConfigResp | null>(null)
const editOpen = ref(false)
const saving = ref(false)
const form = reactive({ configKey: '', configValue: '', name: '', sensitive: false, remark: '' })

function openCreate() {
  editing.value = null
  Object.assign(form, { configKey: '', configValue: '', name: '', sensitive: false, remark: '' })
  editOpen.value = true
}

function openEdit(config: ConfigResp) {
  editing.value = config
  // 敏感参数的值接口不返回明文:回显占位符,原样提交表示保持不变
  Object.assign(form, {
    configKey: config.configKey, configValue: config.configValue, name: config.name,
    sensitive: config.sensitive === 1, remark: config.remark ?? '',
  })
  editOpen.value = true
}

async function save() {
  if (!form.name.trim() || (!editing.value && !form.configKey.trim())) {
    message.warning('请填写参数键和名称')
    return
  }
  saving.value = true
  try {
    if (editing.value) {
      await api.configs.update(editing.value.id, {
        name: form.name.trim(),
        configValue: form.configValue,
        // 已是敏感的参数不能再改成非敏感,所以只在变成敏感时提交
        ...(form.sensitive && editing.value.sensitive === 0 ? { sensitive: 1 } : {}),
        remark: form.remark.trim(),
      })
    } else {
      await api.configs.create({
        configKey: form.configKey.trim(), configValue: form.configValue, name: form.name.trim(),
        sensitive: form.sensitive ? 1 : 0, remark: form.remark.trim() || undefined,
      })
    }
    editOpen.value = false
    message.success('已保存')
    await load()
  } catch (error) {
    reportError(error)
  } finally {
    saving.value = false
  }
}

async function remove(config: ConfigResp) {
  try {
    await api.configs.remove(config.id)
    message.success('已删除')
    await load()
  } catch (error) {
    reportError(error)
  }
}

onMounted(load)
</script>

<template>
  <TablePageLayout>
    <template #search>
      <Form :model="query" layout="inline" @finish="search">
        <Form.Item label="关键字">
          <Input v-model:value="query.keyword" placeholder="参数键 / 名称" allow-clear :maxlength="128" />
        </Form.Item>
        <Form.Item>
          <Space :size="8">
            <Button type="primary" html-type="submit" data-testid="config-search">查询</Button>
            <Button @click="reset">重置</Button>
          </Space>
        </Form.Item>
      </Form>
    </template>

    <template #actions>
      <Button v-permission="'system:config:create'" type="primary" data-testid="config-create" @click="openCreate">新增参数</Button>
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
        <template v-if="column.key === 'configValue'">
          {{ record.configValue }}
          <Tag v-if="record.sensitive === 1" color="orange">敏感</Tag>
        </template>
        <template v-else-if="column.key === 'updatedAt'">{{ formatTime(record.updatedAt) }}</template>
        <template v-else-if="column.key === 'action'">
          <Space :size="8">
            <a v-permission="'system:config:update'" @click="openEdit(record as ConfigResp)">编辑</a>
            <Popconfirm title="确认删除该参数?" @confirm="remove(record as ConfigResp)">
              <a v-permission="'system:config:delete'" class="shi-danger">删除</a>
            </Popconfirm>
          </Space>
        </template>
      </template>
    </Table>
  </TablePageLayout>

  <Modal v-model:open="editOpen" :title="editing ? '编辑参数' : '新增参数'" :confirm-loading="saving" @ok="save">
    <Form :model="form" layout="vertical">
      <Form.Item label="参数键" required extra="创建后不可修改">
        <Input v-model:value="form.configKey" :disabled="!!editing" placeholder="参数键" :maxlength="128" />
      </Form.Item>
      <Form.Item label="名称" required><Input v-model:value="form.name" placeholder="名称" :maxlength="100" /></Form.Item>
      <Form.Item
        label="参数值"
        :extra="editing && editing.sensitive === 1 ? `敏感参数不显示原值;保持 ${MASK} 表示不修改,输入新值则替换` : undefined"
      >
        <Input.TextArea v-model:value="form.configValue" :rows="3" :maxlength="2048" placeholder="参数值" />
      </Form.Item>
      <Form.Item label="敏感参数" extra="敏感参数在所有接口中以占位符返回,且设置后不能取消">
        <Checkbox v-model:checked="form.sensitive" :disabled="editing?.sensitive === 1">值不对外显示</Checkbox>
      </Form.Item>
      <Form.Item label="备注"><Input v-model:value="form.remark" placeholder="备注" :maxlength="255" /></Form.Item>
    </Form>
  </Modal>
</template>

<style scoped>
.shi-danger {
  color: #ff4d4f;
}
</style>
