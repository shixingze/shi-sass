<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const router = useRouter()
const auth = useAuthStore()

const open = ref(false)
const rootRef = ref<HTMLElement | null>(null)

function toggle() { open.value = !open.value }
function close() { open.value = false }

function onDocClick(e: MouseEvent) {
  if (rootRef.value && !rootRef.value.contains(e.target as Node)) close()
}
watch(open, (v) => {
  if (v) document.addEventListener('mousedown', onDocClick)
  else document.removeEventListener('mousedown', onDocClick)
})
onBeforeUnmount(() => document.removeEventListener('mousedown', onDocClick))

function changePassword() { close(); router.push('/change-password') }

async function logout() {
  close()
  await auth.logout()
  await router.replace('/login')
}

const initial = computed(() => {
  const n = auth.me?.nickname || auth.me?.username
  if (!n) return '?'
  return Array.from(n.trim())[0]?.toUpperCase() ?? '?'
})

const tenantLabel = computed(() => {
  const m = auth.me
  if (!m) return ''
  return m.tenantName || m.tenantCode || '—'
})
</script>

<template>
  <div v-if="auth.me" ref="rootRef" class="shi-user">
    <button
      type="button"
      class="shi-user__btn"
      :aria-expanded="open"
      data-testid="user-area"
      @click="toggle"
    >
      <span class="shi-user__avatar" :title="auth.me.nickname">{{ initial }}</span>
      <span class="shi-user__name" data-testid="user-name">{{ auth.me.nickname }}</span>
      <span class="shi-user__caret" aria-hidden="true">▾</span>
    </button>

    <Transition name="user-pop">
      <div v-if="open" class="shi-user__menu" role="menu" @click.stop>
        <div class="shi-user__head">
          <span class="shi-user__avatar shi-user__avatar--lg">{{ initial }}</span>
          <div>
            <div class="shi-user__name-lg">{{ auth.me.nickname }}</div>
            <div class="shi-user__sub">{{ auth.me.username }}</div>
          </div>
        </div>
        <dl class="shi-user__info">
          <div><dt>账号</dt><dd>{{ auth.me.username }}</dd></div>
          <div><dt>昵称</dt><dd>{{ auth.me.nickname }}</dd></div>
          <div><dt>租户</dt><dd>{{ tenantLabel }}</dd></div>
          <div><dt>用户ID</dt><dd>{{ auth.me.userId }}</dd></div>
        </dl>
        <div class="shi-user__sep" />
        <button type="button" class="shi-user__item" @click="changePassword">
          <span>🔑 修改密码</span>
        </button>
        <button type="button" class="shi-user__item shi-user__item--danger" data-testid="logout" @click="logout">
          <span>⏻ 退出登录</span>
        </button>
      </div>
    </Transition>
  </div>
</template>

<style scoped>
.shi-user { position: relative; }

.shi-user__btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 32px;
  padding: 0 8px 0 4px;
  border-radius: 999px;
  background: transparent;
  border: none;
  cursor: pointer;
  color: var(--shi-text);
  font-size: 13px;
  line-height: 1;
  transition: background-color 0.18s ease;
}
.shi-user__btn:hover,
.shi-user__btn[aria-expanded='true'] { background: var(--shi-surface-hover); }

.shi-user__avatar {
  width: 28px;
  height: 28px;
  border-radius: 50%;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  background: var(--shi-primary, #42b883);
  color: #fff;
  font-weight: 600;
  font-size: 12px;
  flex-shrink: 0;
}

.shi-user__name {
  max-width: 110px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.shi-user__caret { font-size: 10px; color: var(--shi-text-muted); }

.shi-user__menu {
  position: absolute;
  right: 0;
  top: calc(100% + 8px);
  min-width: 230px;
  background: var(--shi-surface);
  border: 1px solid var(--shi-border);
  border-radius: 8px;
  box-shadow: var(--shi-shadow-md);
  padding: 6px;
  z-index: 1000;
}

.shi-user__head {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px;
}
.shi-user__avatar--lg {
  width: 40px;
  height: 40px;
  font-size: 16px;
}
.shi-user__name-lg {
  font-size: 14px;
  font-weight: 600;
  color: var(--shi-text);
  line-height: 1.2;
  max-width: 150px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.shi-user__sub { font-size: 12px; color: var(--shi-text-secondary); }

.shi-user__info {
  margin: 0 4px;
  padding: 8px 10px;
  background: var(--shi-surface-2);
  border-radius: 6px;
  font-size: 12px;
  color: var(--shi-text-secondary);
}
.shi-user__info > div {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  padding: 4px 0;
}
.shi-user__info dt { color: var(--shi-text-muted); margin: 0; }
.shi-user__info dd { color: var(--shi-text); margin: 0; }

.shi-user__sep {
  height: 1px;
  background: var(--shi-divider);
  margin: 4px 0;
}

.shi-user__item {
  display: flex;
  align-items: center;
  width: 100%;
  padding: 8px 10px;
  background: transparent;
  border: none;
  border-radius: 6px;
  color: var(--shi-text);
  font-size: 13px;
  cursor: pointer;
  text-align: left;
  transition: background-color 0.18s ease, color 0.18s ease;
}
.shi-user__item:hover {
  background: var(--shi-surface-hover);
  color: var(--shi-primary, #42b883);
}
.shi-user__item--danger:hover {
  background: color-mix(in srgb, #ef4444 14%, transparent);
  color: #ef4444;
}

.user-pop-enter-active,
.user-pop-leave-active { transition: opacity 0.16s ease, transform 0.16s ease; }
.user-pop-enter-from,
.user-pop-leave-to { opacity: 0; transform: translateY(-4px); }
</style>
