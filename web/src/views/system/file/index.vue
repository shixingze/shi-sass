<script setup lang="ts">
import { api } from '@/api'
import type { FileResp } from '@/api'
import {
  AudioOutlined, EyeOutlined, FileExcelOutlined, FileImageOutlined, FileOutlined,
  FilePdfOutlined, FilePptOutlined, FileTextOutlined, FileWordOutlined, FileZipOutlined,
  InboxOutlined, ReloadOutlined, VideoCameraOutlined,
} from '@ant-design/icons-vue'
import { Button, Form, Input, Modal, Popconfirm, Space, Table, UploadDragger, message } from 'ant-design-vue'
import type { UploadFile } from 'ant-design-vue'
import { computed, onMounted, reactive, ref } from 'vue'
import TablePageLayout from '@/components/TablePageLayout.vue'
import { formatBytes, formatTime } from '@/utils/format'
import { reportError } from '@/utils/report'
import { tablePagination } from '@/utils/table'

/**
 * 文件管理。上传走 multipart,下载走带权限校验的接口(而不是静态目录):
 * 后端强制 attachment,图片与 PDF 可以内联预览。
 */
const MAX_BYTES = 20 * 1024 * 1024

/** 与后端 shi.storage.allowed-extensions 保持一致,仅用于文件选择框的过滤提示。 */
const ACCEPT = [
  '.jpg', '.jpeg', '.png', '.gif', '.webp', '.bmp',
  '.pdf', '.txt', '.csv', '.md',
  '.doc', '.docx', '.xls', '.xlsx', '.ppt', '.pptx',
  '.zip', '.7z', '.rar',
  '.mp3', '.mp4', '.wav',
].join(',')

const rows = ref<FileResp[]>([])
const total = ref(0)
const loading = ref(false)
const query = reactive<{ keyword: string; bizType: string; page: number; size: number }>({
  keyword: '', bizType: '', page: 1, size: 10,
})

const columns = [
  { title: '文件名', key: 'name', ellipsis: true },
  { title: '类型', key: 'type', width: 110 },
  { title: '大小', key: 'size', width: 110 },
  { title: '业务类型', dataIndex: 'bizType', key: 'bizType', width: 140, ellipsis: true },
  { title: '上传时间', key: 'createdAt', width: 170 },
  { title: '操作', key: 'action', width: 190 },
]

async function load() {
  loading.value = true
  try {
    const result = await api.files.page({
      keyword: query.keyword.trim(), bizType: query.bizType.trim(), page: query.page, size: query.size,
    })
    rows.value = result.records
    total.value = result.total
  } catch (error) {
    reportError(error)
  } finally {
    loading.value = false
  }
}

function reset() {
  query.keyword = ''
  query.bizType = ''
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

// ------------------------------------------------------------------ 上传

const uploadOpen = ref(false)
const uploading = ref(false)
const fileList = ref<UploadFile[]>([])
const form = reactive({ bizType: '', remark: '' })

function openUpload() {
  fileList.value = []
  form.bizType = ''
  form.remark = ''
  uploadOpen.value = true
}

async function submitUpload() {
  const raw = fileList.value[0]?.originFileObj as File | undefined
  if (!raw) {
    message.warning('请选择要上传的文件')
    return
  }
  if (raw.size > MAX_BYTES) {
    message.warning('单个文件不能超过 20MB')
    return
  }
  uploading.value = true
  try {
    await api.files.upload(raw, {
      bizType: form.bizType.trim() || undefined,
      remark: form.remark.trim() || undefined,
    })
    message.success('已上传')
    uploadOpen.value = false
    await load()
  } catch (error) {
    reportError(error)
  } finally {
    uploading.value = false
  }
}

// ------------------------------------------------------------------ 重命名 / 删除

const editing = ref<FileResp | null>(null)
const renameOpen = ref(false)
const renameName = ref('')
const renaming = ref(false)

function openRename(file: FileResp) {
  editing.value = file
  renameName.value = file.name
  renameOpen.value = true
}

async function submitRename() {
  if (!editing.value) return
  const name = renameName.value.trim()
  if (!name) {
    message.warning('文件名不能为空')
    return
  }
  renaming.value = true
  try {
    await api.files.update(editing.value.id, { name })
    message.success('已保存')
    renameOpen.value = false
    await load()
  } catch (error) {
    reportError(error)
  } finally {
    renaming.value = false
  }
}

async function remove(file: FileResp) {
  try {
    await api.files.remove(file.id)
    message.success('已删除')
    await load()
  } catch (error) {
    reportError(error)
  }
}

// ------------------------------------------------------------------ 下载 / 预览

function download(file: FileResp) {
  const link = document.createElement('a')
  link.href = api.files.contentUrl(file.id)
  link.download = file.name
  document.body.appendChild(link)
  link.click()
  link.remove()
}

function preview(file: FileResp) {
  window.open(api.files.contentUrl(file.id, true), '_blank', 'noopener')
}

const PREVIEWABLE = ['image/jpeg', 'image/png', 'image/gif', 'image/webp', 'image/bmp', 'application/pdf']

const canPreview = (file: FileResp) => PREVIEWABLE.includes(file.contentType.split(';')[0] ?? '')

const TYPE_LABELS: Record<string, string> = {
  jpg: '图片', jpeg: '图片', png: '图片', gif: '图片', webp: '图片', bmp: '图片',
  pdf: 'PDF', txt: '文本', csv: '表格', md: '文本',
  doc: 'Word', docx: 'Word', xls: 'Excel', xlsx: 'Excel', ppt: 'PPT', pptx: 'PPT',
  zip: '压缩包', '7z': '压缩包', rar: '压缩包',
  mp3: '音频', wav: '音频', mp4: '视频',
}

function iconFor(extension: string) {
  if (['jpg', 'jpeg', 'png', 'gif', 'webp', 'bmp'].includes(extension)) return FileImageOutlined
  if (extension === 'pdf') return FilePdfOutlined
  if (['doc', 'docx'].includes(extension)) return FileWordOutlined
  if (['xls', 'xlsx'].includes(extension)) return FileExcelOutlined
  if (['ppt', 'pptx'].includes(extension)) return FilePptOutlined
  if (['zip', '7z', 'rar'].includes(extension)) return FileZipOutlined
  if (['mp3', 'wav'].includes(extension)) return AudioOutlined
  if (extension === 'mp4') return VideoCameraOutlined
  if (['txt', 'csv', 'md'].includes(extension)) return FileTextOutlined
  return FileOutlined
}

const uploadHint = computed(() => `单个文件不超过 ${formatBytes(MAX_BYTES)},支持图片、PDF、Office 文档、压缩包与音视频`)

onMounted(() => {
  void load()
})
</script>

<template>
  <TablePageLayout>
    <template #search>
      <Form :model="query" layout="inline" @finish="search">
        <Form.Item label="文件名">
          <Input v-model:value="query.keyword" placeholder="按文件名搜索" allow-clear :maxlength="100" data-testid="file-keyword" />
        </Form.Item>
        <Form.Item label="业务类型">
          <Input v-model:value="query.bizType" placeholder="如 avatar、contract" allow-clear :maxlength="64" />
        </Form.Item>
        <Form.Item>
          <Space :size="8">
            <Button type="primary" html-type="submit" data-testid="file-search">查询</Button>
            <Button @click="reset">重置</Button>
          </Space>
        </Form.Item>
      </Form>
    </template>

    <template #actions>
      <Button v-permission="'system:file:upload'" type="primary" data-testid="file-upload" @click="openUpload">上传文件</Button>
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
          <span class="shi-file__name">
            <component :is="iconFor((record as FileResp).extension)" class="shi-file__icon" />
            <span class="shi-file__text" :title="(record as FileResp).name">{{ (record as FileResp).name }}</span>
          </span>
        </template>
        <template v-else-if="column.key === 'type'">
          {{ TYPE_LABELS[(record as FileResp).extension] ?? (record as FileResp).extension.toUpperCase() }}
        </template>
        <template v-else-if="column.key === 'size'">
          {{ formatBytes((record as FileResp).sizeBytes) }}
        </template>
        <template v-else-if="column.key === 'bizType'">
          {{ (record as FileResp).bizType ?? '-' }}
        </template>
        <template v-else-if="column.key === 'createdAt'">
          {{ formatTime((record as FileResp).createdAt) }}
        </template>
        <template v-else-if="column.key === 'action'">
          <Space :size="10">
            <a v-permission="'system:file:download'" data-testid="file-download" @click="download(record as FileResp)">下载</a>
            <a v-if="canPreview(record as FileResp)" v-permission="'system:file:download'" @click="preview(record as FileResp)">
              <EyeOutlined /> 预览
            </a>
            <a v-permission="'system:file:update'" data-testid="file-rename" @click="openRename(record as FileResp)">重命名</a>
            <Popconfirm title="删除后不可恢复,确认删除?" @confirm="remove(record as FileResp)">
              <a v-permission="'system:file:delete'" class="shi-danger" data-testid="file-delete">删除</a>
            </Popconfirm>
          </Space>
        </template>
      </template>
    </Table>
  </TablePageLayout>

  <Modal
    v-model:open="uploadOpen"
    title="上传文件"
    :width="560"
    :confirm-loading="uploading"
    ok-text="上传"
    destroy-on-close
    @ok="submitUpload"
  >
    <UploadDragger
      v-model:file-list="fileList"
      :max-count="1"
      :before-upload="() => false"
      :accept="ACCEPT"
      data-testid="file-dragger"
    >
      <p class="ant-upload-drag-icon"><InboxOutlined /></p>
      <p class="ant-upload-text">点击或拖拽文件到这里</p>
      <p class="ant-upload-hint">{{ uploadHint }}</p>
    </UploadDragger>
    <Form :model="form" layout="vertical" class="shi-file__form">
      <Form.Item label="业务类型" extra="可选,用于按用途归集附件,例如 avatar、contract">
        <Input v-model:value="form.bizType" placeholder="avatar" :maxlength="64" />
      </Form.Item>
      <Form.Item label="备注">
        <Input v-model:value="form.remark" placeholder="可选" :maxlength="255" />
      </Form.Item>
    </Form>
  </Modal>

  <Modal
    v-model:open="renameOpen"
    title="重命名"
    :confirm-loading="renaming"
    :width="440"
    @ok="submitRename"
  >
    <Form layout="vertical">
      <Form.Item label="文件名" extra="扩展名由文件内容决定,修改扩展名会被拒绝">
        <Input v-model:value="renameName" :maxlength="255" data-testid="file-name" @press-enter="submitRename" />
      </Form.Item>
    </Form>
  </Modal>
</template>

<style scoped>
.shi-file__name {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
  max-width: 100%;
}

.shi-file__icon {
  flex: none;
  color: var(--shi-text-secondary);
  font-size: 16px;
}

.shi-file__text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.shi-file__form {
  margin-top: 16px;
}
</style>
