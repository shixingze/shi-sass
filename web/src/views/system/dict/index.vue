<script setup lang="ts">
import { api } from '@/api'
import type { DictDataResp, DictTypeResp } from '@/api'
import { Alert, Button, Col, Form, Input, InputNumber, Modal, Popconfirm, Row, Space, Switch, Table, Tag, message } from 'ant-design-vue'
import { ReloadOutlined, SearchOutlined } from '@ant-design/icons-vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { useAuthStore } from '@/stores/auth'
import TablePageLayout from '@/components/TablePageLayout.vue'
import { reportError } from '@/utils/report'
import { tablePagination } from '@/utils/table'

const auth = useAuthStore()

/** 字典是全局数据,只有平台租户能改(服务端强制;这里只是不展示注定会被拒绝的按钮)。 */
const canWrite = computed(() => auth.me?.tenantId === '1')

// ---------------------------------------------------------------- 字典类型

const types = ref<DictTypeResp[]>([])
const typeTotal = ref(0)
const typeLoading = ref(false)
const typeQuery = reactive({ keyword: '', page: 1, size: 10 })
const selected = ref<DictTypeResp | null>(null)

const typeColumns = [
  { title: '类型编码', dataIndex: 'type', key: 'type' },
  { title: '名称', dataIndex: 'name', key: 'name' },
  { title: '状态', key: 'status', width: 80 },
  { title: '操作', key: 'action', width: 120 },
]

async function loadTypes() {
  typeLoading.value = true
  try {
    const result = await api.dicts.pageTypes({ keyword: typeQuery.keyword.trim(), page: typeQuery.page, size: typeQuery.size })
    types.value = result.records
    typeTotal.value = result.total
    if (selected.value && !result.records.some((t) => t.id === selected.value!.id)) {
      selected.value = null
      items.value = []
    }
  } catch (error) {
    reportError(error)
  } finally {
    typeLoading.value = false
  }
}

function searchTypes() {
  typeQuery.page = 1
  void loadTypes()
}

function onTypeTableChange(pagination: { current?: number; pageSize?: number }) {
  typeQuery.page = pagination.current ?? 1
  typeQuery.size = pagination.pageSize ?? typeQuery.size
  void loadTypes()
}

const typeEditing = ref<DictTypeResp | null>(null)
const typeOpen = ref(false)
const typeForm = reactive({ type: '', name: '', status: 0, remark: '' })

function openTypeCreate() {
  typeEditing.value = null
  Object.assign(typeForm, { type: '', name: '', status: 0, remark: '' })
  typeOpen.value = true
}

function openTypeEdit(type: DictTypeResp) {
  typeEditing.value = type
  Object.assign(typeForm, { type: type.type, name: type.name, status: type.status, remark: type.remark ?? '' })
  typeOpen.value = true
}

async function saveType() {
  if (!typeForm.name.trim() || (!typeEditing.value && !typeForm.type.trim())) {
    message.warning('请填写类型编码和名称')
    return
  }
  try {
    if (typeEditing.value) {
      await api.dicts.updateType(typeEditing.value.id, { name: typeForm.name.trim(), status: typeForm.status, remark: typeForm.remark.trim() })
    } else {
      await api.dicts.createType({ type: typeForm.type.trim(), name: typeForm.name.trim(), remark: typeForm.remark.trim() || undefined })
    }
    typeOpen.value = false
    message.success('已保存')
    await loadTypes()
  } catch (error) {
    reportError(error)
  }
}

async function removeType(type: DictTypeResp) {
  try {
    await api.dicts.removeType(type.id)
    message.success('已删除')
    await loadTypes()
  } catch (error) {
    reportError(error)
  }
}

// ---------------------------------------------------------------- 字典数据

const items = ref<DictDataResp[]>([])
const itemLoading = ref(false)

const itemColumns = [
  { title: '标签', dataIndex: 'label', key: 'label' },
  { title: '值', dataIndex: 'value', key: 'value' },
  { title: '排序', dataIndex: 'sort', key: 'sort', width: 70 },
  { title: '状态', key: 'status', width: 80 },
  { title: '操作', key: 'action', width: 120 },
]

async function select(type: DictTypeResp) {
  selected.value = type
  itemLoading.value = true
  try {
    items.value = await api.dicts.listData(type.type)
  } catch (error) {
    reportError(error)
  } finally {
    itemLoading.value = false
  }
}

const itemEditing = ref<DictDataResp | null>(null)
const itemOpen = ref(false)
const itemForm = reactive({ label: '', value: '', sort: 0, color: '', status: 0, remark: '' })

function openItemCreate() {
  itemEditing.value = null
  Object.assign(itemForm, { label: '', value: '', sort: 0, color: '', status: 0, remark: '' })
  itemOpen.value = true
}

function openItemEdit(item: DictDataResp) {
  itemEditing.value = item
  Object.assign(itemForm, {
    label: item.label, value: item.value, sort: item.sort, color: item.color ?? '', status: item.status, remark: item.remark ?? '',
  })
  itemOpen.value = true
}

async function saveItem() {
  if (!selected.value) return
  if (!itemForm.label.trim() || (!itemEditing.value && !itemForm.value.trim())) {
    message.warning('请填写标签和值')
    return
  }
  try {
    if (itemEditing.value) {
      await api.dicts.updateData(itemEditing.value.id, {
        label: itemForm.label.trim(), sort: itemForm.sort, color: itemForm.color.trim(),
        status: itemForm.status, remark: itemForm.remark.trim(),
      })
    } else {
      await api.dicts.createData({
        dictType: selected.value.type, label: itemForm.label.trim(), value: itemForm.value.trim(),
        sort: itemForm.sort, color: itemForm.color.trim() || undefined, remark: itemForm.remark.trim() || undefined,
      })
    }
    itemOpen.value = false
    message.success('已保存')
    await select(selected.value)
  } catch (error) {
    reportError(error)
  }
}

async function removeItem(item: DictDataResp) {
  if (!selected.value) return
  try {
    await api.dicts.removeData(item.id)
    message.success('已删除')
    await select(selected.value)
  } catch (error) {
    reportError(error)
  }
}

onMounted(loadTypes)
</script>

<template>
  <div class="shi-page">
    <Alert
      v-if="!canWrite"
      type="info"
      show-icon
      message="字典是全局数据,所有租户可查看,只有平台管理员可以修改"
    />

    <Row :gutter="12">
      <Col :span="12">
        <TablePageLayout title="字典类型">
          <template #actions>
            <Button
              v-if="canWrite"
              v-permission="'system:dict:create'"
              type="primary"
              data-testid="dict-type-create"
              @click="openTypeCreate"
            >新增类型</Button>
          </template>

          <template #extra>
            <Input
              v-model:value="typeQuery.keyword"
              placeholder="类型编码 / 名称"
              allow-clear
              :maxlength="100"
              style="width: 180px"
              @press-enter="searchTypes"
              @change="!typeQuery.keyword && searchTypes()"
            >
              <template #prefix><SearchOutlined /></template>
            </Input>
            <Button type="text" title="刷新" :loading="typeLoading" @click="loadTypes">
              <template #icon><ReloadOutlined /></template>
            </Button>
          </template>

          <Table
            :columns="typeColumns"
            :data-source="types"
            :loading="typeLoading"
            row-key="id"
            size="small"
            :pagination="tablePagination(typeQuery, typeTotal)"
            :custom-row="(record: DictTypeResp) => ({ onClick: () => select(record), class: selected?.id === record.id ? 'shi-row-selected' : '' })"
            @change="onTypeTableChange"
          >
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'status'">
                <Tag :color="record.status === 0 ? 'success' : 'default'">{{ record.status === 0 ? '启用' : '停用' }}</Tag>
              </template>
              <template v-else-if="column.key === 'action'">
                <Space v-if="canWrite" :size="8" @click.stop>
                  <a v-permission="'system:dict:update'" @click="openTypeEdit(record as DictTypeResp)">编辑</a>
                  <Popconfirm title="确认删除该字典类型?(其下不能有数据)" @confirm="removeType(record as DictTypeResp)">
                    <a v-permission="'system:dict:delete'" class="shi-danger">删除</a>
                  </Popconfirm>
                </Space>
              </template>
            </template>
          </Table>
        </TablePageLayout>
      </Col>

      <Col :span="12">
        <TablePageLayout :title="selected ? `${selected.name}(${selected.type})` : '未选择字典类型'">
          <template #actions>
            <Button
              v-if="canWrite && selected"
              v-permission="'system:dict:create'"
              type="primary"
              data-testid="dict-data-create"
              @click="openItemCreate"
            >新增数据</Button>
          </template>

          <template #extra>
            <Button type="text" title="刷新" :loading="itemLoading" @click="selected && select(selected)">
              <template #icon><ReloadOutlined /></template>
            </Button>
          </template>

          <Table :columns="itemColumns" :data-source="items" :loading="itemLoading" row-key="id" size="small" :pagination="false">
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'status'">
                <Tag :color="record.status === 0 ? 'success' : 'default'">{{ record.status === 0 ? '启用' : '停用' }}</Tag>
              </template>
              <template v-else-if="column.key === 'action'">
                <Space v-if="canWrite" :size="8">
                  <a v-permission="'system:dict:update'" @click="openItemEdit(record as DictDataResp)">编辑</a>
                  <Popconfirm title="确认删除该字典数据?" @confirm="removeItem(record as DictDataResp)">
                    <a v-permission="'system:dict:delete'" class="shi-danger">删除</a>
                  </Popconfirm>
                </Space>
              </template>
            </template>
          </Table>
        </TablePageLayout>
      </Col>
    </Row>
  </div>

  <Modal v-model:open="typeOpen" :title="typeEditing ? '编辑字典类型' : '新增字典类型'" @ok="saveType">
    <Form :model="typeForm" layout="vertical">
      <Form.Item label="类型编码" required extra="小写字母开头,只含小写字母、数字、下划线;创建后不可修改">
        <Input v-model:value="typeForm.type" :disabled="!!typeEditing" placeholder="类型编码" :maxlength="100" />
      </Form.Item>
      <Form.Item label="名称" required><Input v-model:value="typeForm.name" placeholder="名称" :maxlength="100" /></Form.Item>
      <Form.Item v-if="typeEditing" label="启用">
        <Switch :checked="typeForm.status === 0" @change="(v: boolean | string | number) => (typeForm.status = v ? 0 : 1)" />
      </Form.Item>
      <Form.Item label="备注"><Input v-model:value="typeForm.remark" placeholder="备注" :maxlength="255" /></Form.Item>
    </Form>
  </Modal>

  <Modal v-model:open="itemOpen" :title="itemEditing ? '编辑字典数据' : '新增字典数据'" @ok="saveItem">
    <Form :model="itemForm" layout="vertical">
      <Form.Item label="标签" required><Input v-model:value="itemForm.label" placeholder="显示标签" :maxlength="100" /></Form.Item>
      <Form.Item label="值" required extra="业务数据里保存的是值,创建后不可修改">
        <Input v-model:value="itemForm.value" :disabled="!!itemEditing" placeholder="字典值" :maxlength="100" />
      </Form.Item>
      <Form.Item label="排序"><InputNumber v-model:value="itemForm.sort" :min="0" :max="9999" /></Form.Item>
      <Form.Item label="颜色"><Input v-model:value="itemForm.color" placeholder="例如 success / #1677ff" :maxlength="32" /></Form.Item>
      <Form.Item v-if="itemEditing" label="启用">
        <Switch :checked="itemForm.status === 0" @change="(v: boolean | string | number) => (itemForm.status = v ? 0 : 1)" />
      </Form.Item>
      <Form.Item label="备注"><Input v-model:value="itemForm.remark" placeholder="备注" :maxlength="255" /></Form.Item>
    </Form>
  </Modal>
</template>

<style scoped>
.shi-danger {
  color: #ff4d4f;
}
:deep(.shi-row-selected td) {
  background: var(--shi-tint) !important;
}
:deep(.ant-table-row) {
  cursor: pointer;
}
</style>
