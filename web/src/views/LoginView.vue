<script setup lang="ts">
import { ApiError, ErrorCodes, api } from '@/api'
import type { TenantOption } from '@/api'
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Button, Checkbox, Form, Input, Select } from 'ant-design-vue'
import type { Rule } from 'ant-design-vue/es/form'
import { useAuthStore } from '@/stores/auth'
import { safeRedirect } from '@/utils/safe-redirect'

const TENANT_KEY = 'shi.tenantCode'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

const formRef = ref()
const form = reactive({
  // 用 undefined 而不是 '':Select 把 '' 当成"已选中的空值",占位符就不会显示
  tenantCode: (() => {
    try { return localStorage.getItem(TENANT_KEY) ?? undefined } catch { return undefined }
  })(),
  username: '',
  password: '',
})
const remember = ref(!!form.tenantCode)
const submitting = ref(false)
const errorMessage = ref('')

// 租户下拉:未登录可用,只返回启用租户的编码与名称
const tenants = ref<TenantOption[]>([])
const tenantLoading = ref(false)
/** 接口不可用时退回手填,保证登录页不会因为拿不到列表就登不进去 */
const tenantFallback = ref(false)

const tenantOptions = computed(() => {
  const list = tenants.value.map((t) => ({ value: t.code, label: `${t.name}(${t.code})` }))
  // 记住的租户如果已被停用/删除,补一个同名选项,避免选中值显示成空白
  if (form.tenantCode && !list.some((o) => o.value === form.tenantCode)) {
    list.unshift({ value: form.tenantCode, label: form.tenantCode })
  }
  return list
})

async function loadTenants() {
  tenantLoading.value = true
  try {
    tenants.value = await api.auth.tenants()
    // 只有一个租户时直接选中,少点一次
    if (!form.tenantCode && tenants.value.length === 1) form.tenantCode = tenants.value[0].code
  } catch {
    tenantFallback.value = true
  } finally {
    tenantLoading.value = false
  }
}

onMounted(loadTenants)

// 规则集中声明。用 antd 导出的 Rule 类型标注,避免 trigger 数组被推成 string[]。
const rules: Record<string, Rule[]> = {
  tenantCode: [{ required: true, message: '请选择租户', trigger: ['blur', 'change'] }],
  username: [{ required: true, message: '请输入用户名', trigger: ['blur', 'change'] }],
  password: [{ required: true, message: '请输入密码', trigger: ['blur', 'change'] }],
}

async function submit() {
  errorMessage.value = ''
  try {
    await formRef.value?.validate()
  } catch {
    // 校验失败：保留红框 / 错误提示，直接返回
    return
  }

  submitting.value = true
  try {
    await auth.login({
      tenantCode: (form.tenantCode ?? '').trim(),
      username: form.username.trim(),
      password: form.password,
    })
    if (remember.value) {
      try { localStorage.setItem(TENANT_KEY, (form.tenantCode ?? '').trim()) } catch { /* ignore */ }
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
          <h3 class="shi-login-heading">欢迎回来</h3>
          <span class="shi-login-subtitle">请登录以继续使用系统</span>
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
          ref="formRef"
          :model="form"
          :rules="rules"
          layout="vertical"
          class="shi-login-form"
        >
          <Form.Item label="租户" name="tenantCode">
            <Select
              v-if="!tenantFallback"
              v-model:value="form.tenantCode"
              :options="tenantOptions"
              :loading="tenantLoading"
              show-search
              option-filter-prop="label"
              placeholder="请选择租户"
              size="large"
              data-testid="login-tenant"
            />
            <Input
              v-else
              v-model:value="form.tenantCode"
              placeholder="请输入租户编码"
              :maxlength="32"
              autocomplete="organization"
              size="large"
            />
          </Form.Item>

          <Form.Item label="用户名" name="username">
            <Input
              v-model:value="form.username"
              placeholder="请输入用户名"
              :maxlength="64"
              autocomplete="username"
              size="large"
            />
          </Form.Item>

          <Form.Item label="密码" name="password">
            <!-- 用 Input.Password 才有右侧"眼睛",可以切换明文预览;裸 Input + type=password 没有 -->
            <Input.Password
              v-model:value="form.password"
              placeholder="请输入密码"
              :maxlength="128"
              autocomplete="current-password"
              size="large"
              @press-enter="submit"
            />
          </Form.Item>

          <Form.Item>
            <div class="shi-login-row">
              <Checkbox v-model:checked="remember">记住租户</Checkbox>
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
              @click="submit"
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

.shi-login-heading {
  margin: 0 0 4px;
  font-size: 22px;
  font-weight: 600;
  color: #1f2937;
}

.shi-login-subtitle {
  font-size: 14px;
  color: #6b7280;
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