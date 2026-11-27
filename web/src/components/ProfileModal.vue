<script setup lang="ts">
import type { ProfileResp, ProfileUpdateReq } from '@/api'
import { useAuthStore } from '@/stores/auth'
import { Button, Col, Form, Input, Modal, Row, message } from 'ant-design-vue'
import { computed, reactive, ref, watch } from 'vue'
import { api } from '@/api'
import { reportError } from '@/utils/report'

/**
 * 个人资料:头像、昵称、邮箱、手机号可改;账号、租户、部门只读。
 * 邮箱与手机号接口返回的是脱敏值,原样提交表示不修改,只有真正编辑过的字段才会进入请求体。
 */
const props = defineProps<{ open: boolean }>()
const emit = defineEmits<{ (e: 'update:open', value: boolean): void }>()

const AVATAR_MAX_BYTES = 2 * 1024 * 1024
const AVATAR_TYPES = ['image/jpeg', 'image/png', 'image/gif', 'image/webp']

const auth = useAuthStore()
const loading = ref(false)
const saving = ref(false)
const uploading = ref(false)
const profile = ref<ProfileResp | null>(null)
const fileInput = ref<HTMLInputElement | null>(null)
const avatarFailed = ref(false)

const form = reactive({ nickname: '', email: '', mobile: '' })
/** 打开弹窗时的脱敏回显值:用来判断哪些字段真的被编辑过。 */
const original = reactive({ email: '', mobile: '' })

const avatarUrl = computed(() =>
  profile.value?.avatar && !avatarFailed.value ? api.auth.avatarUrl(profile.value.avatar) : '',
)

const initial = computed(() => {
  const name = form.nickname || profile.value?.nickname || profile.value?.username || ''
  return Array.from(name.trim())[0]?.toUpperCase() ?? '?'
})

function close() { emit('update:open', false) }

async function load() {
  loading.value = true
  avatarFailed.value = false
  try {
    const data = await api.auth.profile()
    profile.value = data
    form.nickname = data.nickname
    form.email = data.email ?? ''
    form.mobile = data.mobile ?? ''
    original.email = form.email
    original.mobile = form.mobile
  } catch (error) {
    reportError(error)
    close()
  } finally {
    loading.value = false
  }
}

watch(() => props.open, (open) => {
  if (open) void load()
})

function pickAvatar() { fileInput.value?.click() }

async function onFile(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  // 允许连续选择同一个文件:清空后 change 才会再次触发
  input.value = ''
  if (!file) return
  if (!AVATAR_TYPES.includes(file.type)) {
    message.warning('头像只支持 JPG、PNG、GIF、WebP')
    return
  }
  if (file.size > AVATAR_MAX_BYTES) {
    message.warning('头像不能超过 2MB')
    return
  }
  uploading.value = true
  try {
    profile.value = await auth.uploadAvatar(file)
    avatarFailed.value = false
    message.success('头像已更新')
  } catch (error) {
    reportError(error)
  } finally {
    uploading.value = false
  }
}

async function removeAvatar() {
  uploading.value = true
  try {
    profile.value = await auth.removeAvatar()
    avatarFailed.value = false
    message.success('已移除头像')
  } catch (error) {
    reportError(error)
  } finally {
    uploading.value = false
  }
}

async function save() {
  const nickname = form.nickname.trim()
  if (!nickname) {
    message.warning('昵称不能为空')
    return
  }
  const email = form.email.trim()
  // 只有真正编辑过的值才做格式校验:脱敏回显值(如 b***@example.com / 138****8000)原样提交表示不修改
  if (email !== original.email && email && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
    message.warning('邮箱格式不正确')
    return
  }
  const mobile = form.mobile.trim()
  if (mobile !== original.mobile && mobile && !/^[0-9+\-() ]{5,32}$/.test(mobile)) {
    message.warning('手机号格式不正确')
    return
  }

  const req: ProfileUpdateReq = { nickname }
  if (email !== original.email) req.email = email
  if (mobile !== original.mobile) req.mobile = mobile

  saving.value = true
  try {
    await auth.updateProfile(req)
    message.success('已保存')
    close()
  } catch (error) {
    reportError(error)
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <Modal
    :open="props.open"
    title="个人资料"
    :width="520"
    :confirm-loading="saving"
    :mask-closable="!saving"
    ok-text="保存"
    destroy-on-close
    @ok="save"
    @cancel="close"
  >
    <div v-if="profile" class="shi-profile__avatar" data-testid="profile-avatar">
      <img
        v-if="avatarUrl"
        :src="avatarUrl"
        alt="头像"
        class="shi-profile__avatar-img"
        @error="avatarFailed = true"
      />
      <span v-else class="shi-profile__avatar-text">{{ initial }}</span>
      <div class="shi-profile__avatar-side">
        <div class="shi-profile__avatar-actions">
          <Button size="small" :loading="uploading" data-testid="profile-avatar-change" @click="pickAvatar">
            更换头像
          </Button>
          <a v-if="profile.avatar" class="shi-profile__remove" @click="removeAvatar">移除</a>
        </div>
        <div class="shi-profile__avatar-hint">JPG / PNG / GIF / WebP,不超过 2MB,选择后立即生效</div>
      </div>
      <input
        ref="fileInput"
        type="file"
        accept="image/jpeg,image/png,image/gif,image/webp"
        class="shi-profile__file"
        @change="onFile"
      />
    </div>

    <div v-if="profile" class="shi-profile__meta" data-testid="profile-meta">
      <span>{{ profile.username }}</span>
      <span v-if="profile.tenantName" class="shi-profile__dot">·</span>
      <span v-if="profile.tenantName">{{ profile.tenantName }}</span>
      <span v-if="profile.deptName" class="shi-profile__dot">·</span>
      <span v-if="profile.deptName">{{ profile.deptName }}</span>
    </div>

    <Form layout="vertical" :disabled="loading">
      <Row :gutter="16">
        <Col :span="12">
          <Form.Item label="昵称" required>
            <Input v-model:value="form.nickname" :maxlength="64" data-testid="profile-nickname" />
          </Form.Item>
        </Col>
        <Col :span="12">
          <Form.Item label="手机号" extra="脱敏显示,原样保存不会覆盖">
            <Input v-model:value="form.mobile" :maxlength="32" data-testid="profile-mobile" />
          </Form.Item>
        </Col>
        <Col :span="24">
          <Form.Item label="邮箱" extra="脱敏显示,原样保存不会覆盖;清空表示删除">
            <Input v-model:value="form.email" :maxlength="128" data-testid="profile-email" />
          </Form.Item>
        </Col>
      </Row>
    </Form>

    <p class="shi-profile__tip">账号、租户与所属部门由管理员维护,如需调整请联系管理员。</p>
  </Modal>
</template>

<style scoped>
.shi-profile__avatar {
  display: flex;
  align-items: center;
  gap: 14px;
  margin: 0 0 14px;
}

.shi-profile__avatar-img,
.shi-profile__avatar-text {
  flex: none;
  width: 56px;
  height: 56px;
  border-radius: var(--shi-radius-lg);
}

.shi-profile__avatar-img {
  display: block;
  border: 1px solid var(--shi-border);
  background: var(--shi-surface-2);
  object-fit: cover;
}

.shi-profile__avatar-text {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  background: var(--shi-primary);
  color: #fff;
  font-size: 22px;
  font-weight: 500;
  line-height: 1;
}

.shi-profile__avatar-side {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
}

.shi-profile__avatar-actions {
  display: flex;
  align-items: center;
  gap: 12px;
}

.shi-profile__remove {
  color: var(--shi-text-secondary);
  font-size: 12px;
  cursor: pointer;
}
.shi-profile__remove:hover { color: #ef4444; }

.shi-profile__avatar-hint {
  color: var(--shi-text-muted);
  font-size: 12px;
  line-height: 1.4;
}

.shi-profile__file { display: none; }

.shi-profile__meta {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 0 0 16px;
  padding: 8px 10px;
  border-radius: var(--shi-radius-sm);
  background: var(--shi-surface-2);
  color: var(--shi-text-secondary);
  font-size: 12px;
  line-height: 1.4;
}

.shi-profile__dot { color: var(--shi-text-muted); }

.shi-profile__tip {
  margin: 0;
  color: var(--shi-text-muted);
  font-size: 12px;
  line-height: 1.5;
}
</style>
