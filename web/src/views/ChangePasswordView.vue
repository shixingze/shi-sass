<script setup lang="ts">
import { ApiError } from '@/api'
import { Alert, Button, Card, Form, Input, message } from 'ant-design-vue'
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()

const form = reactive({ oldPassword: '', newPassword: '', confirm: '' })
const submitting = ref(false)
const errorMessage = ref('')

async function submit() {
  errorMessage.value = ''
  // 这里的校验只是减少无谓的请求;密码策略以服务端为准
  if (form.newPassword !== form.confirm) {
    errorMessage.value = '两次输入的新密码不一致'
    return
  }
  submitting.value = true
  try {
    await auth.changePassword({ oldPassword: form.oldPassword, newPassword: form.newPassword })
    message.success('密码已修改')
    await router.replace('/')
  } catch (error) {
    errorMessage.value = error instanceof ApiError ? error.message : '修改失败,请稍后重试'
  } finally {
    submitting.value = false
    form.oldPassword = ''
    form.newPassword = ''
    form.confirm = ''
  }
}

async function logout() {
  await auth.logout()
  await router.replace('/login')
}
</script>

<template>
  <div class="shi-change-password">
    <Card class="shi-card" title="修改密码" :bordered="false">
      <Alert
        v-if="auth.me?.mustChangePassword"
        type="warning"
        show-icon
        message="首次登录或密码已被重置,请先修改密码后再继续使用"
        class="shi-gap"
      />
      <Alert v-if="errorMessage" type="error" show-icon :message="errorMessage" class="shi-gap" data-testid="change-password-error" />
      <Form :model="form" layout="vertical" @finish="submit">
        <Form.Item label="原密码">
          <Input.Password v-model:value="form.oldPassword" placeholder="原密码" :maxlength="128" autocomplete="current-password" />
        </Form.Item>
        <Form.Item label="新密码" extra="至少 10 位,同时包含字母和数字">
          <Input.Password v-model:value="form.newPassword" placeholder="新密码" :maxlength="128" autocomplete="new-password" />
        </Form.Item>
        <Form.Item label="确认新密码">
          <Input.Password v-model:value="form.confirm" placeholder="再次输入新密码" :maxlength="128" autocomplete="new-password" />
        </Form.Item>
        <Button type="primary" html-type="submit" block :loading="submitting" data-testid="change-password-submit">确认修改</Button>
        <Button type="link" block @click="logout">退出登录</Button>
      </Form>
    </Card>
  </div>
</template>

<style scoped>
.shi-change-password {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--shi-content-bg, #f0f2f5);
}
.shi-card {
  width: 420px;
  box-shadow: 0 4px 24px rgba(0, 0, 0, 0.08);
}
.shi-gap {
  margin-bottom: 16px;
}
</style>
