<script setup lang="ts">
import { api } from '@/api'
import type { DeptResp, RoleBrief, UserResp } from '@/api'
import { Button, Col, Form, Input, Modal, Popconfirm, Row, Select, Space, Table, Tag, message } from 'ant-design-vue'
import { ReloadOutlined } from '@ant-design/icons-vue'
import { computed, onMounted, reactive, ref } from 'vue'
import AuditHistoryDrawer from '@/components/AuditHistoryDrawer.vue'
import TablePageLayout from '@/components/TablePageLayout.vue'
import { useAuthStore } from '@/stores/auth'
import { formatTime } from '@/utils/format'
import { reportError } from '@/utils/report'
import { tablePagination } from '@/utils/table'

const auth = useAuthStore()

const rows = ref<UserResp[]>([])
const total = ref(0)
const loading = ref(false)
const depts = ref<DeptResp[]>([])
const roleOptions = ref<RoleBrief[]>([])
const query = reactive<{ keyword: string; status?: number; deptId?: string; page: number; size: number }>({
  keyword: '',
  page: 1,
  size: 10,
})

const deptNames = computed(() => new Map(depts.value.map((d) => [d.id, d.name])))
/** 部门下拉:按层级缩进(列表只含当前数据范围内的部门)。 */
const deptOptions = computed(() => {
  const byId = new Map(depts.value.map((d) => [d.id, d]))
  const depth = (d: DeptResp): number => {
    let level = 0
    for (let p = byId.get(d.parentId); p && level < 10; p = byId.get(p.parentId)) level += 1
    return level
  }
  return depts.value.map((d) => ({ value: d.id, label: `${'　'.repeat(depth(d))}${d.name}` }))
})
const roleSelectOptions = computed(() =>
  roleOptions.value.map((r) => ({ value: r.id, label: r.status === 0 ? r.name : `${r.name}(已停用)`, disabled: r.status !== 0 })),
)

const columns = [
  { title: '登录名', dataIndex: 'username', key: 'username' },
  { title: '姓名', dataIndex: 'nickname', key: 'nickname' },
  { title: '部门', key: 'dept' },
  { title: '角色', key: 'roles' },
  { title: '状态', key: 'status', width: 110 },
  { title: '最近登录', key: 'lastLoginAt', width: 150 },
  { title: '操作', key: 'action', width: 430 },
]

function isSelf(user: UserResp): boolean {
  return auth.me?.userId === user.id
}

function isLocked(user: UserResp): boolean {
  return !!user.lockedUntil && new Date(`${user.lockedUntil}Z`).getTime() > Date.now()
}

async function load() {
  loading.value = true
  try {
    const result = await api.users.page({
      keyword: query.keyword.trim(),
      status: query.status,
      deptId: query.deptId,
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

function search() {
  query.page = 1
  void load()
}

/** 清空搜索条件并回到第一页 */
function reset() {
  query.keyword = ''
  query.deptId = undefined
  query.status = undefined
  search()
}

function onTableChange(pagination: { current?: number; pageSize?: number }) {
  query.page = pagination.current ?? 1
  query.size = pagination.pageSize ?? query.size
  void load()
}

async function loadReferences() {
  // 部门、角色只是下拉数据,拿不到(例如没有对应权限)不影响列表本身
  const [deptResult, roleResult] = await Promise.allSettled([api.depts.list(), api.roles.options()])
  if (deptResult.status === 'fulfilled') depts.value = deptResult.value
  if (roleResult.status === 'fulfilled') roleOptions.value = roleResult.value
}

// ---------------------------------------------------------------- 新增 / 编辑

const editing = ref<UserResp | null>(null)
const editOpen = ref(false)
const saving = ref(false)
const form = reactive({
  username: '', password: '', nickname: '', deptId: undefined as string | undefined,
  email: '', mobile: '', remark: '', roleIds: [] as string[],
})
// 编辑时输入框里一开始是接口返回的脱敏值(如 138****5678),不能原样提交回去,否则会把真实号码覆盖掉:
// 只有用户改动过才提交。记下打开时(或查看明文后)的原始值用于比较。
const original = reactive({ email: '', mobile: '' })
const revealing = ref(false)

function openCreate() {
  editing.value = null
  Object.assign(form, { username: '', password: '', nickname: '', deptId: undefined, email: '', mobile: '', remark: '', roleIds: [] })
  Object.assign(original, { email: '', mobile: '' })
  editOpen.value = true
}

function openEdit(user: UserResp) {
  editing.value = user
  Object.assign(form, {
    username: user.username, password: '', nickname: user.nickname, deptId: user.deptId ?? undefined,
    email: user.email ?? '', mobile: user.mobile ?? '', remark: user.remark ?? '', roleIds: [],
  })
  Object.assign(original, { email: form.email, mobile: form.mobile })
  editOpen.value = true
}

/** 查看邮箱和手机号明文:需要 data:unmask,服务端每次调用都写审计。 */
async function reveal() {
  if (!editing.value) return
  revealing.value = true
  try {
    const sensitive = await api.users.sensitive(editing.value.id)
    // 只替换用户还没改动过的字段,不覆盖正在输入的内容
    if (form.email === original.email) form.email = sensitive.email ?? ''
    if (form.mobile === original.mobile) form.mobile = sensitive.mobile ?? ''
    original.email = sensitive.email ?? ''
    original.mobile = sensitive.mobile ?? ''
    message.info('已显示明文,本次查看已记入审计')
  } catch (error) {
    reportError(error)
  } finally {
    revealing.value = false
  }
}

async function save() {
  if (!form.nickname.trim() || !form.deptId) {
    message.warning('请填写姓名并选择部门')
    return
  }
  saving.value = true
  try {
    if (editing.value) {
      await api.users.update(editing.value.id, {
        nickname: form.nickname.trim(),
        deptId: form.deptId,
        // 未改动的联系方式不提交(留空字符串表示清空,所以用 undefined 表示"不修改")
        email: form.email.trim() === original.email ? undefined : form.email.trim(),
        mobile: form.mobile.trim() === original.mobile ? undefined : form.mobile.trim(),
        remark: form.remark.trim(),
      })
    } else {
      if (!form.username.trim() || !form.password) {
        message.warning('请填写登录名和初始密码')
        saving.value = false
        return
      }
      await api.users.create({
        username: form.username.trim(),
        password: form.password,
        nickname: form.nickname.trim(),
        deptId: form.deptId,
        email: form.email.trim() || undefined,
        mobile: form.mobile.trim() || undefined,
        remark: form.remark.trim() || undefined,
        roleIds: form.roleIds,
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

// ---------------------------------------------------------------- 单项操作

async function run(action: () => Promise<unknown>, success: string) {
  try {
    await action()
    message.success(success)
    await load()
  } catch (error) {
    reportError(error)
  }
}

const toggleStatus = (user: UserResp) =>
  run(() => api.users.setStatus(user.id, user.status === 0 ? 1 : 0), user.status === 0 ? '已停用,该用户的在线会话已失效' : '已启用')
const unlock = (user: UserResp) => run(() => api.users.unlock(user.id), '已解锁')
const remove = (user: UserResp) => run(() => api.users.remove(user.id), '已删除')
const forceLogout = async (user: UserResp) => {
  try {
    const result = await api.users.forceLogout(user.id)
    message.success(`已强制下线 ${result.kickedSessions} 个会话`)
  } catch (error) {
    reportError(error)
  }
}

// ---------------------------------------------------------------- 分配角色

const history = ref<UserResp | null>(null)
const roleTarget = ref<UserResp | null>(null)
const roleIds = ref<string[]>([])

function openRoles(user: UserResp) {
  roleTarget.value = user
  roleIds.value = user.roles.map((r) => r.id)
}

async function saveRoles() {
  if (!roleTarget.value) return
  const target = roleTarget.value
  try {
    await api.users.assignRoles(target.id, roleIds.value)
    roleTarget.value = null
    message.success('角色已更新,对方在线时下一次操作即生效')
    await load()
  } catch (error) {
    reportError(error)
  }
}

// ---------------------------------------------------------------- 重置密码

const resetTarget = ref<UserResp | null>(null)
const resetPassword = ref('')
const generated = ref<string | null>(null)

function openReset(user: UserResp) {
  resetTarget.value = user
  resetPassword.value = ''
  generated.value = null
}

async function doReset() {
  if (!resetTarget.value) return
  try {
    const result = await api.users.resetPassword(resetTarget.value.id, resetPassword.value || undefined)
    if (result.generatedPassword) {
      generated.value = result.generatedPassword
    } else {
      resetTarget.value = null
      message.success('密码已重置,该用户下次登录必须修改密码')
    }
    await load()
  } catch (error) {
    reportError(error)
  }
}

onMounted(() => {
  void load()
  void loadReferences()
})
</script>

<template>
  <TablePageLayout>
    <template #search>
      <Form :model="query" layout="inline" @finish="search">
        <Form.Item label="关键字">
          <Input v-model:value="query.keyword" placeholder="登录名 / 姓名 / 手机号" allow-clear :maxlength="64" />
        </Form.Item>
        <Form.Item label="部门">
          <Select v-model:value="query.deptId" :options="deptOptions" placeholder="全部" allow-clear style="width: 180px" />
        </Form.Item>
        <Form.Item label="状态">
          <Select
            v-model:value="query.status"
            :options="[{ value: 0, label: '启用' }, { value: 1, label: '停用' }]"
            placeholder="全部"
            allow-clear
            style="width: 100px"
          />
        </Form.Item>
        <Form.Item>
          <Space :size="8">
            <Button type="primary" html-type="submit" data-testid="user-search">查询</Button>
            <Button @click="reset">重置</Button>
          </Space>
        </Form.Item>
      </Form>
    </template>

    <template #actions>
      <Button v-permission="'system:user:create'" type="primary" data-testid="user-create" @click="openCreate">新增用户</Button>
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
        <template v-if="column.key === 'dept'">{{ deptNames.get(record.deptId) ?? record.deptId ?? '-' }}</template>
        <template v-else-if="column.key === 'roles'">
          <Tag v-for="role in record.roles" :key="role.id" :color="role.status === 0 ? 'blue' : 'default'">{{ role.name }}</Tag>
          <span v-if="!record.roles.length" class="shi-muted">无</span>
        </template>
        <template v-else-if="column.key === 'status'">
          <Tag :color="record.status === 0 ? 'success' : 'default'">{{ record.status === 0 ? '启用' : '停用' }}</Tag>
          <Tag v-if="isLocked(record as UserResp)" color="warning">已锁定</Tag>
          <Tag v-if="record.mustChangePassword" color="processing">待改密</Tag>
        </template>
        <template v-else-if="column.key === 'lastLoginAt'">{{ formatTime(record.lastLoginAt) }}</template>
        <template v-else-if="column.key === 'action'">
          <Space wrap :size="4">
            <a v-permission="'system:user:update'" @click="openEdit(record as UserResp)">编辑</a>
            <template v-if="!isSelf(record as UserResp)">
              <a v-permission="'system:user:assign-role'" @click="openRoles(record as UserResp)">角色</a>
              <a v-permission="'audit:history:view'" data-testid="user-history" @click="history = record as UserResp">变更历史</a>
              <a v-permission="'system:user:reset-password'" @click="openReset(record as UserResp)">重置密码</a>
              <Popconfirm :title="record.status === 0 ? '停用后该用户的在线会话立即失效,确认?' : '确认启用该用户?'" @confirm="toggleStatus(record as UserResp)">
                <a v-permission="'system:user:status'">{{ record.status === 0 ? '停用' : '启用' }}</a>
              </Popconfirm>
              <a v-if="isLocked(record as UserResp)" v-permission="'system:user:update'" @click="unlock(record as UserResp)">解锁</a>
              <Popconfirm title="确认让该用户的所有会话下线?" @confirm="forceLogout(record as UserResp)">
                <a v-permission="'system:user:force-logout'">强制下线</a>
              </Popconfirm>
              <Popconfirm title="确认删除该用户?" @confirm="remove(record as UserResp)">
                <a v-permission="'system:user:delete'" class="shi-danger">删除</a>
              </Popconfirm>
            </template>
          </Space>
        </template>
      </template>
    </Table>
  </TablePageLayout>

  <Modal
    v-model:open="editOpen"
    :title="editing ? '编辑用户' : '新增用户'"
    :confirm-loading="saving"
    :width="640"
    @ok="save"
  >
    <!-- 字段较多,改成两列:每行两个,备注独占一行,弹窗不用再上下滚动 -->
    <Form :model="form" layout="vertical">
      <Row :gutter="16">
        <Col :span="12">
          <Form.Item label="登录名" required>
            <Input v-model:value="form.username" :disabled="!!editing" placeholder="登录名" :maxlength="64" />
          </Form.Item>
        </Col>
        <Col :span="12">
          <Form.Item label="姓名" required>
            <Input v-model:value="form.nickname" placeholder="姓名" :maxlength="64" />
          </Form.Item>
        </Col>

        <Col v-if="!editing" :span="12">
          <Form.Item label="初始密码" required extra="首次登录须修改">
            <Input.Password v-model:value="form.password" placeholder="初始密码" :maxlength="128" autocomplete="new-password" />
          </Form.Item>
        </Col>
        <!-- 编辑态这一格放"查看明文":它揭开的正是下面两个联系方式字段 -->
        <Col v-else-if="auth.has('data:unmask')" :span="12">
          <Form.Item label="联系方式">
            <a data-testid="user-reveal" :class="{ 'shi-muted': revealing }" @click="reveal">查看明文(记入审计)</a>
          </Form.Item>
        </Col>
        <!-- 上面两格都不出现时,部门独占一行,避免左边空出半格 -->
        <Col :span="editing && !auth.has('data:unmask') ? 24 : 12">
          <Form.Item label="部门" required>
            <Select v-model:value="form.deptId" :options="deptOptions" placeholder="选择部门" />
          </Form.Item>
        </Col>

        <Col v-if="!editing" :span="24">
          <Form.Item label="角色">
            <Select v-model:value="form.roleIds" mode="multiple" :options="roleSelectOptions" placeholder="可稍后再分配" />
          </Form.Item>
        </Col>

        <Col :span="12">
          <Form.Item label="邮箱"><Input v-model:value="form.email" placeholder="邮箱" :maxlength="128" /></Form.Item>
        </Col>
        <Col :span="12">
          <Form.Item label="手机号"><Input v-model:value="form.mobile" placeholder="手机号" :maxlength="32" /></Form.Item>
        </Col>
        <Col :span="24">
          <Form.Item label="备注"><Input v-model:value="form.remark" placeholder="备注" :maxlength="255" /></Form.Item>
        </Col>
      </Row>
    </Form>
  </Modal>

  <Modal :open="!!roleTarget" :title="`分配角色:${roleTarget?.username ?? ''}`" @ok="saveRoles" @cancel="roleTarget = null">
    <Select v-model:value="roleIds" mode="multiple" :options="roleSelectOptions" style="width: 100%" placeholder="选择角色" />
    <p class="shi-hint">只能分配权限和数据范围不超过你自己的角色。</p>
  </Modal>

  <Modal
    :open="!!resetTarget"
    :title="`重置密码:${resetTarget?.username ?? ''}`"
    :footer="generated ? null : undefined"
    @ok="doReset"
    @cancel="resetTarget = null"
  >
    <template v-if="generated">
      <p>新密码(<b>仅显示这一次</b>,请立即安全地告知对方,对方首次登录必须修改):</p>
      <Input :value="generated" readonly data-testid="generated-password" />
      <Button style="margin-top: 12px" @click="resetTarget = null">我已记录</Button>
    </template>
    <template v-else>
      <Input.Password v-model:value="resetPassword" placeholder="留空则由系统生成随机密码" :maxlength="128" autocomplete="new-password" />
      <p class="shi-hint">重置后该用户的所有在线会话立即失效。</p>
    </template>
  </Modal>
  <AuditHistoryDrawer
    :open="!!history"
    biz-type="user"
    :biz-id="history?.id ?? ''"
    :title="`变更历史:${history?.username ?? ''}`"
    @update:open="history = null"
  />
</template>

<style scoped>
/* 卡片、表格区域的样式统一由 style/shi.css 的「列表页」一节提供,页面内只放局部补充 */
.shi-muted {
  color: var(--shi-text-muted);
}
.shi-hint {
  margin-top: 8px;
  color: var(--shi-text-muted);
  font-size: 12px;
}
.shi-danger {
  color: #ff4d4f;
}
</style>
