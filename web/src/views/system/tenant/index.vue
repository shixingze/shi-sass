<script setup lang="ts">
import { api } from '@/api'
import type { PackageBrief, TenantAdminResp, TenantResp } from '@/api'
import {
  Alert, Button, Col, DatePicker, Form, Input, InputNumber, Modal, Popconfirm, Row, Select, Space, Switch, Table, Tag, Typography, message,
} from 'ant-design-vue'
import { onMounted, reactive, ref } from 'vue'
import AuditHistoryDrawer from '@/components/AuditHistoryDrawer.vue'
import { formatTime, localInputToUtc, utcToLocalInput } from '@/utils/format'
import TablePageLayout from '@/components/TablePageLayout.vue'
import { reportError } from '@/utils/report'
import { tablePagination } from '@/utils/table'

const rows = ref<TenantResp[]>([])
const total = ref(0)
const loading = ref(false)
const packages = ref<PackageBrief[]>([])
const query = reactive<{ keyword: string; status?: number; packageId?: string; page: number; size: number }>({
  keyword: '',
  page: 1,
  size: 10,
})

const columns = [
  { title: '编码', dataIndex: 'code', key: 'code' },
  { title: '名称', dataIndex: 'name', key: 'name' },
  { title: '套餐', dataIndex: 'packageName', key: 'packageName' },
  { title: '联系人', key: 'contact' },
  { title: '账号上限', key: 'maxUsers', width: 100 },
  { title: '到期时间', key: 'expireAt', width: 150 },
  { title: '状态', key: 'status', width: 90 },
  { title: '操作', key: 'action', width: 330 },
]

async function load() {
  loading.value = true
  try {
    const result = await api.tenants.page({
      keyword: query.keyword.trim(),
      status: query.status,
      packageId: query.packageId,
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

async function loadPackages() {
  try {
    packages.value = await api.packages.options()
  } catch (error) {
    reportError(error)
  }
}

/** 清空搜索条件并回到第一页 */
function reset() {
  query.keyword = ''
  query.packageId = undefined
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

// ---------------------------------------------------------------- 新增 / 编辑

interface TenantForm {
  code: string
  name: string
  packageId: string | undefined
  contactName: string
  contactPhone: string
  domain: string
  /** -1 不限 */
  maxUsers: number
  /** 日期选择器的值("YYYY-MM-DD HH:mm:ss"),空表示永久有效 */
  expireAt: string | undefined
  status: number
  remark: string
  adminUsername: string
  adminNickname: string
  adminPassword: string
}

const blank = (): TenantForm => ({
  code: '', name: '', packageId: undefined, contactName: '', contactPhone: '', domain: '', maxUsers: -1, expireAt: undefined,
  status: 0, remark: '', adminUsername: 'admin', adminNickname: '', adminPassword: '',
})

const editing = ref<TenantResp | null>(null)
const editOpen = ref(false)
const saving = ref(false)
const form = reactive<TenantForm>(blank())

function openCreate() {
  editing.value = null
  Object.assign(form, blank())
  editOpen.value = true
}

function openEdit(tenant: TenantResp) {
  editing.value = tenant
  Object.assign(form, blank(), {
    code: tenant.code,
    name: tenant.name,
    packageId: tenant.packageId,
    // 联系人、联系电话是脱敏值:原样提交表示不修改
    contactName: tenant.contactName ?? '',
    contactPhone: tenant.contactPhone ?? '',
    domain: tenant.domain ?? '',
    maxUsers: tenant.maxUsers,
    expireAt: utcToLocalInput(tenant.expireAt) || undefined,
    status: tenant.status,
    remark: tenant.remark ?? '',
  })
  editOpen.value = true
}

/** 平台租户的套餐固定为内置套餐(不在下拉选项里),单独补一个选项用于显示。 */
function packageOptions() {
  const options = packages.value.map((p) => ({ value: p.id, label: p.name }))
  const current = editing.value
  if (current && !options.some((o) => o.value === current.packageId)) {
    options.unshift({ value: current.packageId, label: current.packageName ?? current.packageId })
  }
  return options
}

const created = ref<{ code: string; username: string; password?: string } | null>(null)

async function save() {
  if (!form.name.trim() || !form.packageId || (!editing.value && (!form.code.trim() || !form.adminUsername.trim()))) {
    message.warning('请填写必填项')
    return
  }
  saving.value = true
  try {
    if (editing.value) {
      await api.tenants.update(editing.value.id, {
        name: form.name.trim(),
        packageId: form.packageId,
        contactName: form.contactName.trim(),
        contactPhone: form.contactPhone.trim(),
        domain: form.domain.trim(),
        maxUsers: form.maxUsers,
        expireAt: localInputToUtc(form.expireAt) ?? null,
        status: form.status,
        remark: form.remark.trim(),
      })
      message.success('已保存,在线用户下次操作即按新配置生效')
    } else {
      const result = await api.tenants.create({
        code: form.code.trim(),
        name: form.name.trim(),
        packageId: form.packageId,
        contactName: form.contactName.trim() || undefined,
        contactPhone: form.contactPhone.trim() || undefined,
        domain: form.domain.trim() || undefined,
        maxUsers: form.maxUsers,
        expireAt: localInputToUtc(form.expireAt),
        remark: form.remark.trim() || undefined,
        adminUsername: form.adminUsername.trim(),
        adminNickname: form.adminNickname.trim() || undefined,
        adminPassword: form.adminPassword || undefined,
      })
      created.value = { code: result.tenant.code, username: result.adminUsername, password: result.initialPassword }
    }
    editOpen.value = false
    await load()
  } catch (error) {
    reportError(error)
  } finally {
    saving.value = false
  }
}

async function toggle(tenant: TenantResp, enabled: boolean) {
  try {
    await api.tenants.setStatus(tenant.id, enabled ? 0 : 1)
    message.success(enabled ? '已启用' : '已停用,该租户的在线用户下次操作即被退出')
  } catch (error) {
    reportError(error)
  } finally {
    await load()
  }
}

async function remove(tenant: TenantResp) {
  try {
    await api.tenants.remove(tenant.id)
    message.success('已删除')
    await load()
  } catch (error) {
    reportError(error)
  }
}

// ---------------------------------------------------------------- 重置租户管理员密码

/** 平台不能管理租户内的用户,租户管理员忘记密码时,这是唯一的找回途径:要选账号、写原因,全部记入审计。 */
const resetTarget = ref<TenantResp | null>(null)
const resetOpen = ref(false)
const resetLoading = ref(false)
const resetting = ref(false)
const resetAdmins = ref<TenantAdminResp[]>([])
const resetForm = reactive<{ userId: string | undefined; reason: string; newPassword: string }>({
  userId: undefined,
  reason: '',
  newPassword: '',
})
const resetResult = ref<{ tenant: string; username: string; password?: string } | null>(null)

const resetOptions = () =>
  resetAdmins.value.map((a) => ({
    value: a.userId,
    label: `${a.username}(${a.nickname})${a.status === 0 ? '' : ' 已停用'}`,
    disabled: a.status !== 0,
  }))

async function openReset(tenant: TenantResp) {
  resetTarget.value = tenant
  resetAdmins.value = []
  Object.assign(resetForm, { userId: undefined, reason: '', newPassword: '' })
  resetOpen.value = true
  resetLoading.value = true
  try {
    resetAdmins.value = await api.tenants.admins(tenant.id)
    const usable = resetAdmins.value.filter((a) => a.status === 0)
    if (usable.length === 1) resetForm.userId = usable[0]!.userId
  } catch (error) {
    reportError(error)
    resetOpen.value = false
  } finally {
    resetLoading.value = false
  }
}

async function submitReset() {
  const tenant = resetTarget.value
  if (!tenant || !resetForm.userId) {
    message.warning('请选择要重置的管理员账号')
    return
  }
  if (resetForm.reason.trim().length < 4) {
    message.warning('请填写重置原因(至少 4 个字),它会记入审计')
    return
  }
  resetting.value = true
  try {
    const result = await api.tenants.resetAdminPassword(tenant.id, {
      userId: resetForm.userId,
      reason: resetForm.reason.trim(),
      newPassword: resetForm.newPassword || undefined,
    })
    const admin = resetAdmins.value.find((a) => a.userId === resetForm.userId)
    resetResult.value = { tenant: tenant.code, username: admin?.username ?? '', password: result.generatedPassword }
    resetOpen.value = false
  } catch (error) {
    reportError(error)
  } finally {
    resetting.value = false
  }
}

const history = ref<TenantResp | null>(null)

onMounted(() => {
  void load()
  void loadPackages()
})
</script>

<template>
  <TablePageLayout>
    <template #search>
      <Form :model="query" layout="inline" @finish="search">
        <Form.Item label="关键字">
          <Input v-model:value="query.keyword" placeholder="编码 / 名称" allow-clear :maxlength="64" />
        </Form.Item>
        <Form.Item label="套餐">
          <Select
            v-model:value="query.packageId"
            allow-clear
            placeholder="全部"
            style="width: 160px"
            :options="packages.map((p) => ({ value: p.id, label: p.name }))"
          />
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
            <Button type="primary" html-type="submit" data-testid="tenant-search">查询</Button>
            <Button @click="reset">重置</Button>
          </Space>
        </Form.Item>
      </Form>
    </template>

    <template #actions>
      <Button v-permission="'system:tenant:create'" type="primary" data-testid="tenant-create" @click="openCreate">新增租户</Button>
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
        <template v-if="column.key === 'code'">
          {{ record.code }} <Tag v-if="record.platform" color="purple">平台</Tag>
        </template>
        <template v-else-if="column.key === 'contact'">
          {{ [record.contactName, record.contactPhone].filter(Boolean).join(' ') || '-' }}
        </template>
        <template v-else-if="column.key === 'maxUsers'">{{ record.maxUsers < 0 ? '不限' : record.maxUsers }}</template>
        <template v-else-if="column.key === 'expireAt'">{{ record.expireAt ? formatTime(record.expireAt) : '永久' }}</template>
        <template v-else-if="column.key === 'status'">
          <Switch
            v-if="!record.platform"
            v-permission="'system:tenant:update'"
            size="small"
            :checked="record.status === 0"
            data-testid="tenant-status"
            @change="(v: boolean | string | number) => toggle(record as TenantResp, !!v)"
          />
          <Tag v-else color="success">启用</Tag>
        </template>
        <template v-else-if="column.key === 'action'">
          <Space :size="8">
            <a v-permission="'system:tenant:update'" data-testid="tenant-edit" @click="openEdit(record as TenantResp)">编辑</a>
            <a
              v-if="!record.platform"
              v-permission="'system:tenant:reset-admin-password'"
              data-testid="tenant-reset-admin"
              @click="openReset(record as TenantResp)"
            >重置管理员密码</a>
            <a v-permission="'audit:history:view'" @click="history = record as TenantResp">变更历史</a>
            <Popconfirm v-if="!record.platform" title="确认删除该租户?其用户将无法登录" @confirm="remove(record as TenantResp)">
              <a v-permission="'system:tenant:delete'" class="shi-danger" data-testid="tenant-delete">删除</a>
            </Popconfirm>
          </Space>
        </template>
      </template>
    </Table>
  </TablePageLayout>

  <Modal
    v-model:open="editOpen"
    :title="editing ? `编辑租户:${editing.code}` : '新增租户'"
    :confirm-loading="saving"
    :width="720"
    @ok="save"
  >
    <Alert
      v-if="editing && !editing.platform"
      type="warning"
      show-icon
      message="更换套餐会立即同步该租户的授权;停用或设置过去的到期时间会让其在线用户下次操作即被退出"
      style="margin-bottom: 16px"
    />
    <!-- 两列布局:租户基础信息 + 管理员账号分区块,避免一长条下滚 -->
    <Form :model="form" layout="vertical">
      <Row :gutter="16">
        <Col :span="12">
          <Form.Item label="编码" required extra="登录时使用,创建后不可修改">
            <Input v-model:value="form.code" :disabled="!!editing" placeholder="如 acme" :maxlength="32" />
          </Form.Item>
        </Col>
        <Col :span="12">
          <Form.Item label="名称" required>
            <Input v-model:value="form.name" placeholder="租户名称" :maxlength="64" />
          </Form.Item>
        </Col>

        <Col :span="12">
          <Form.Item label="套餐" required>
            <Select
              v-model:value="form.packageId"
              :disabled="editing?.platform"
              :options="packageOptions()"
              placeholder="选择套餐"
            />
          </Form.Item>
        </Col>
        <Col :span="12">
          <Form.Item label="绑定域名" extra="留空表示不绑定,可用任意域名访问">
            <Input v-model:value="form.domain" placeholder="如 acme.example.com" :maxlength="128" />
          </Form.Item>
        </Col>

        <Col :span="12">
          <Form.Item label="联系人">
            <Input v-model:value="form.contactName" placeholder="联系人姓名" :maxlength="64" />
          </Form.Item>
        </Col>
        <Col :span="12">
          <Form.Item label="联系电话" :extra="editing ? '原样保留表示不修改' : undefined">
            <Input v-model:value="form.contactPhone" placeholder="手机或座机" :maxlength="32" />
          </Form.Item>
        </Col>

        <Col :span="12">
          <Form.Item label="账号上限" extra="-1 表示不限">
            <InputNumber v-model:value="form.maxUsers" :min="-1" :max="1000000" style="width: 100%" />
          </Form.Item>
        </Col>
        <Col v-if="!editing?.platform" :span="12">
          <Form.Item label="到期时间" extra="留空表示永久有效">
            <DatePicker
              v-model:value="form.expireAt"
              show-time
              value-format="YYYY-MM-DD HH:mm:ss"
              format="YYYY-MM-DD HH:mm:ss"
              :placeholder="'选择到期时间'"
              style="width: 100%"
              data-testid="tenant-expire"
            />
          </Form.Item>
        </Col>

        <Col :span="24">
          <Form.Item label="备注"><Input v-model:value="form.remark" placeholder="备注" :maxlength="255" /></Form.Item>
        </Col>

        <Col v-if="editing && !editing.platform" :span="12">
          <Form.Item label="启用" extra="停用后该租户的在线用户下次操作即被退出">
            <Switch
              :checked="form.status === 0"
              checked-children="启用"
              un-checked-children="停用"
              @change="(v: boolean | string | number) => (form.status = v ? 0 : 1)"
            />
          </Form.Item>
        </Col>
      </Row>

      <template v-if="!editing">
        <div class="shi-form-section">初始管理员</div>
        <Row :gutter="16">
          <Col :span="12">
            <Form.Item label="登录名" required extra="创建后不可修改">
              <Input v-model:value="form.adminUsername" placeholder="登录名" :maxlength="64" />
            </Form.Item>
          </Col>
          <Col :span="12">
            <Form.Item label="姓名">
              <Input v-model:value="form.adminNickname" placeholder="租户管理员" :maxlength="64" />
            </Form.Item>
          </Col>
          <Col :span="24">
            <Form.Item label="初始密码" extra="留空由系统生成(只显示一次);首次登录必须修改">
              <Input.Password v-model:value="form.adminPassword" placeholder="留空自动生成" autocomplete="new-password" :maxlength="128" />
            </Form.Item>
          </Col>
        </Row>
      </template>
    </Form>
  </Modal>

  <Modal :open="!!created" title="租户已创建" :footer="null" :closable="false" :mask-closable="false">
    <Alert
      type="success"
      show-icon
      :message="`租户 ${created?.code} 已创建,初始管理员:${created?.username}`"
      style="margin-bottom: 12px"
    />
    <template v-if="created?.password">
      <p>初始密码(<b>只显示这一次</b>,请立即交给租户管理员;首次登录必须修改):</p>
      <Typography.Paragraph copyable code data-testid="initial-password">{{ created.password }}</Typography.Paragraph>
    </template>
    <p v-else>初始密码为您设置的密码;首次登录必须修改。</p>
    <Button type="primary" data-testid="created-close" @click="created = null">我已保存</Button>
  </Modal>

  <Modal
    v-model:open="resetOpen"
    :title="`重置管理员密码:${resetTarget?.code ?? ''}`"
    :confirm-loading="resetting"
    :ok-button-props="{ disabled: resetLoading || !resetForm.userId, ...{ 'data-testid': 'reset-admin-submit' } }"
    ok-text="重置密码"
    @ok="submitReset"
  >
    <Alert
      type="warning"
      show-icon
      message="该账号的所有会话会立即退出,新密码首次登录必须修改。操作人、租户、账号和原因都会记入审计。"
      style="margin-bottom: 16px"
    />
    <Alert
      v-if="!resetLoading && resetAdmins.length === 0"
      type="error"
      show-icon
      message="该租户没有管理员账号"
      style="margin-bottom: 16px"
    />
    <Form layout="vertical">
      <Form.Item label="管理员账号" required>
        <Select
          v-model:value="resetForm.userId"
          :loading="resetLoading"
          :options="resetOptions()"
          placeholder="选择要重置的管理员"
          data-testid="reset-admin-user"
        />
      </Form.Item>
      <Form.Item label="重置原因" required extra="例如:工单号、管理员离职、遗失密码的核实方式">
        <Input.TextArea v-model:value="resetForm.reason" :rows="3" :maxlength="200" show-count data-testid="reset-admin-reason" />
      </Form.Item>
      <Form.Item label="新密码" extra="留空由系统生成随机密码(只显示一次)">
        <Input.Password v-model:value="resetForm.newPassword" autocomplete="new-password" :maxlength="128" />
      </Form.Item>
    </Form>
  </Modal>

  <Modal :open="!!resetResult" title="管理员密码已重置" :footer="null" :closable="false" :mask-closable="false">
    <Alert
      type="success"
      show-icon
      :message="`租户 ${resetResult?.tenant} 的管理员 ${resetResult?.username} 已重置,原有会话已退出`"
      style="margin-bottom: 12px"
    />
    <template v-if="resetResult?.password">
      <p>新密码(<b>只显示这一次</b>,请通过安全渠道交给管理员;首次登录必须修改):</p>
      <Typography.Paragraph copyable code data-testid="reset-admin-password">{{ resetResult.password }}</Typography.Paragraph>
    </template>
    <p v-else>新密码为您设置的密码;首次登录必须修改。</p>
    <Button type="primary" data-testid="reset-admin-close" @click="resetResult = null">我已保存</Button>
  </Modal>

  <AuditHistoryDrawer
    :open="!!history"
    biz-type="tenant"
    :biz-id="history?.id ?? ''"
    :title="`变更历史:${history?.name ?? ''}`"
    @update:open="history = null"
  />
</template>

<style scoped>
.shi-danger {
  color: #ff4d4f;
}
/* 弹窗里的分区标题:一条细分隔线 + 左对齐小标题,和上面的字段左边缘齐平 */
.shi-form-section {
  margin: 4px 0 16px;
  padding-top: 16px;
  border-top: 1px solid var(--shi-divider);
  color: var(--shi-text-secondary);
  font-size: 13px;
  font-weight: 500;
}
</style>
