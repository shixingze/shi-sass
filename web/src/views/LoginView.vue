<script setup lang="ts">
import { ApiError, ErrorCodes } from '@/api'
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Button, Checkbox, Form, Input, Typography } from 'ant-design-vue'
import { useAuthStore } from '@/stores/auth'
import { safeRedirect } from '@/utils/safe-redirect'

const useForm = Form.useForm

const TENANT_KEY = 'shi.tenantCode'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

const form = reactive({
  tenantCode: (() => {
    try { return localStorage.getItem(TENANT_KEY) ?? '' } catch { return '' }
  })(),
  username: '',
  password: '',
})
const remember = ref(!!form.tenantCode)
const submitting = ref(false)
const errorMessage = ref('')

// 规则集中声明，校验在 blur 和 input 时触发，输入框改值即可看到红框 / 错误提示
const rules = {
  tenantCode: [{ required: true, trigger: ['blur', 'input'], message: '请输入租户编码' }],
  username: [{ required: true, trigger: ['blur', 'input'], message: '请输入用户名' }],
  password: [{ required: true, trigger: ['blur', 'input'], message: '请输入密码' }],
}

const { validate, validateInfos, clearValidate } = useForm(form, rules)

async function submit() {
  errorMessage.value = ''
  try {
    await validate()
  } catch {
    // 校验失败：保留红框 / 错误提示，直接返回
    return
  }

  submitting.value = true
  try {
    await auth.login({
      tenantCode: form.tenantCode.trim(),
      username: form.username.trim(),
      password: form.password,
    })
    if (remember.value) {
      try { localStorage.setItem(TENANT_KEY, form.tenantCode.trim()) } catch { /* ignore */ }
    }
    await router.replace(safeRedirect(route.query.redirect))
  } catch (error) {
    form.password = ''
    if (error instanceof ApiError) {
      errorMessage.value =
        error.code === ErrorCodes.LOGIN_FAILED || error.code === ErrorCodes.TOO_MANY_REQUESTS
          ? error.message
          : `登录失败(${error.message})`
      if (error.traceId) errorMessage.value += `  [${error.traceId}]`
    } else {
      errorMessage.value = '无法连接服务器，请稍后重试'
    }
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div class="shi-login">
    <!-- 左侧品牌区 -->
    <aside class="shi-login-brand">
      <div class="shi-login-brand-inner">
        <div class="shi-login-brand-logo">
          <svg viewBox="0 0 40 40" width="48" height="48" fill="none">
            <rect width="40" height="40" rx="10" fill="rgba(255,255,255,0.15)" />
            <path d="M12 20h16M20 12v16" stroke="#fff" stroke-width="2.5" stroke-linecap="round" />
          </svg>
          <span class="shi-login-brand-name">SHI</span>
        </div>
        <h1 class="shi-login-brand-title">
          构建高效<br />协作平台
        </h1>
        <p class="shi-login-brand-desc">
          统一身份认证，灵活权限控制<br />
          适用于多租户 SaaS 业务场景
        </p>
      </div>
    </aside>

    <!-- 右侧登录表单区 -->
    <main class="shi-login-main">
      <div class="shi-login-form-wrap">
        <div class="shi-login-form-header">
          <Typography.Title :level="3">欢迎回来</Typography.Title>
          <Typography.Text type="secondary">请登录以继续使用系统</Typography.Text>
        </div>

        <div
          v-if="errorMessage"
          class="shi-login-error"
          role="alert"
          data-testid="login-error"
        >
          {{ errorMessage }}
        </div>

        <Form
          layout="vertical"
          class="shi-login-form"
        >
          <Form.Item
            label="租户编码"
            v-bind="validateInfos.tenantCode"
          >
            <Input
              v-model:value="form.tenantCode"
              placeholder="请输入租户编码"
              :maxlength="32"
              autocomplete="organization"
              size="large"
            />
          </Form.Item>

          <Form.Item
            label="用户名"
            v-bind="validateInfos.username"
          >
            <Input
              v-model:value="form.username"
              placeholder="请输入用户名"
              :maxlength="64"
              autocomplete="username"
              size="large"
            />
          </Form.Item>

          <Form.Item
            label="密码"
            v-bind="validateInfos.password"
          >
            <Input.Password
              v-model:value="form.password"
              placeholder="请输入密码"
              :maxlength="128"
              autocomplete="current-password"
              size="large"
            />
          </Form.Item>

          <Form.Item>
            <div class="shi-login-row">
              <Checkbox v-model:checked="remember">记住租户编码</Checkbox>
              <a href="#" class="shi-login-link">忘记密码？</a>
            </div>
          </Form.Item>

          <Form.Item>
            <Button
              type="primary"
              block
              size="large"
              :loading="submitting"
              data-testid="login-submit"
              @click.prevent="submit"
            >
              登录
            </Button>
          </Form.Item>
        </Form>
      </div>
    </main>
  </div>
</template>

<style scoped>
.shi-login {
  min-height: 100vh;
  display: grid;
  grid-template-columns: 1fr 480px;
  font-family: 'PingFang SC', 'Microsoft YaHei', -apple-system, BlinkMacSystemFont, sans-serif;
}

/* ── 左侧品牌区 ─────────────────────────────────────────────────── */
.shi-login-brand {
  background: linear-gradient(160deg, #0f172a 0%, #1e3a5f 55%, #0ea5e9 100%);
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 60px;
  overflow: hidden;
}

.shi-login-brand::before {
  content: '';
  position: absolute;
  width: 700px;
  height: 700px;
  border-radius: 50%;
  background: radial-gradient(circle, rgba(255,255,255,0.06) 0%, transparent 65%);
  top: -250px;
  left: -200px;
  pointer-events: none;
}

.shi-login-brand::after {
  content: '';
  position: absolute;
  width: 400px;
  height: 400px;
  border-radius: 50%;
  background: radial-gradient(circle, rgba(14,165,233,0.2) 0%, transparent 65%);
  bottom: -150px;
  right: -100px;
  pointer-events: none;
}

.shi-login-brand-inner {
  position: relative;
  z-index: 1;
  max-width: 420px;
}

.shi-login-brand-logo {
  display: flex;
  align-items: center;
  gap: 14px;
  margin-bottom: 48px;
}

.shi-login-brand-name {
  font-size: 32px;
  font-weight: 700;
  color: #ffffff;
  letter-spacing: 6px;
}

.shi-login-brand-title {
  font-size: 44px;
  font-weight: 700;
  line-height: 1.2;
  margin: 0 0 24px;
  color: #ffffff;
}

.shi-login-brand-desc {
  font-size: 16px;
  color: rgba(255, 255, 255, 0.65);
  margin: 0;
  line-height: 1.8;
}

/* ── 右侧表单区 ─────────────────────────────────────────────────── */
.shi-login-main {
  display: flex;
  align-items: center;
  justify-content: center;
  background: #ffffff;
  padding: 40px;
}

.shi-login-form-wrap {
  width: 100%;
  max-width: 340px;
}

.shi-login-form-header {
  margin-bottom: 32px;
}

.shi-login-form-header :deep(.ant-typography) {
  display: block;
}

.shi-login-error {
  margin-bottom: 20px;
  padding: 12px 16px;
  border-radius: 8px;
  background: #fff2f0;
  border: 1px solid #ffccc7;
  color: #ff4d4f;
  font-size: 13px;
  line-height: 1.5;
}

.shi-login-form :deep(.ant-form-item-label > label) {
  font-weight: 500;
  color: #374151;
}

.shi-login-form :deep(.ant-input-lg),
.shi-login-form :deep(.ant-input-affix-wrapper-lg) {
  border-radius: 8px;
  border-color: #e5e7eb;
  background: #f9fafb;
}

.shi-login-form :deep(.ant-input-lg:hover),
.shi-login-form :deep(.ant-input-affix-wrapper-lg:hover) {
  border-color: #93c5fd;
  background: #ffffff;
}

.shi-login-form :deep(.ant-input-lg:focus),
.shi-login-form :deep(.ant-input-affix-wrapper-lg:focus),
.shi-login-form :deep(.ant-input-affix-wrapper-lg-focused) {
  border-color: #3b82f6;
  box-shadow: 0 0 0 3px rgba(59, 130, 246, 0.12);
  background: #ffffff;
}

.shi-login-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.shi-login-link {
  font-size: 14px;
  color: #3b82f6;
  text-decoration: none;
}

.shi-login-link:hover {
  text-decoration: underline;
}

/* ── 响应式 ─────────────────────────────────────────────────────── */
@media (max-width: 900px) {
  .shi-login {
    grid-template-columns: 1fr;
    grid-template-rows: auto 1fr;
  }

  .shi-login-brand {
    min-height: 260px;
    padding: 40px 24px;
  }

  .shi-login-brand-inner {
    text-align: center;
  }

  .shi-login-brand-logo {
    justify-content: center;
    margin-bottom: 28px;
  }

  .shi-login-brand-title {
    font-size: 32px;
    margin-bottom: 16px;
  }

  .shi-login-main {
    padding: 32px 24px;
  }
}

@media (max-width: 480px) {
  .shi-login-brand-title {
    font-size: 26px;
  }

  .shi-login-brand-desc {
    font-size: 14px;
  }

  .shi-login-form-wrap {
    max-width: 100%;
  }
}
</style>
