<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { api } from '@/api'
import { useAuthStore } from '@/stores/auth'
import ProfileModal from '@/components/ProfileModal.vue'

const router = useRouter()
const auth = useAuthStore()

const open = ref(false)
const profileOpen = ref(false)
const rootRef = ref<HTMLElement | null>(null)
const avatarFailed = ref(false)

// 换了头像或重新登录后允许重新尝试加载
watch(() => auth.me?.avatar, () => { avatarFailed.value = false })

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

function openProfile() { close(); profileOpen.value = true }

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

const avatarUrl = computed(() =>
  auth.me?.avatar && !avatarFailed.value ? api.auth.avatarUrl(auth.me.avatar) : '',
)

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
      <img
        v-if="avatarUrl"
        :src="avatarUrl"
        :alt="auth.me.nickname"
        :title="auth.me.nickname"
        class="shi-user__avatar shi-user__avatar--img"
        @error="avatarFailed = true"
      />
      <span v-else class="shi-user__avatar" :title="auth.me.nickname">{{ initial }}</span>
      <span class="shi-user__name" data-testid="user-name">{{ auth.me.nickname }}</span>
      <span class="shi-user__caret" aria-hidden="true" />
    </button>

    <Transition name="user-pop">
      <div v-if="open" class="shi-user__menu" role="menu" @click.stop>
        <div class="shi-user__head">
          <img
            v-if="avatarUrl"
            :src="avatarUrl"
            :alt="auth.me.nickname"
            class="shi-user__avatar shi-user__avatar--lg shi-user__avatar--img"
            @error="avatarFailed = true"
          />
          <span v-else class="shi-user__avatar shi-user__avatar--lg">{{ initial }}</span>
          <div class="shi-user__identity">
            <div class="shi-user__name-lg">{{ auth.me.nickname }}</div>
            <div class="shi-user__meta">{{ auth.me.username }} · {{ tenantLabel }}</div>
          </div>
        </div>

        <div class="shi-user__sep" />

        <div class="shi-user__items">
          <button type="button" class="shi-user__item" data-testid="profile-open" @click="openProfile">
            个人资料
          </button>
          <button type="button" class="shi-user__item" data-testid="change-password" @click="changePassword">
            修改密码
          </button>
        </div>

        <div class="shi-user__sep" />

        <div class="shi-user__items">
          <button type="button" class="shi-user__item shi-user__item--danger" data-testid="logout" @click="logout">
            退出登录
          </button>
        </div>
      </div>
    </Transition>

    <ProfileModal v-model:open="profileOpen" />
  </div>
</template>

<style scoped>
.shi-user { position: relative; line-height: 1; }

.shi-user__btn {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  height: 32px;
  padding: 0 7px 0 4px;
  border: none;
  border-radius: var(--shi-radius);
  background: transparent;
  color: var(--shi-text);
  font-size: 13px;
  line-height: 1;
  cursor: pointer;
  transition: background-color 0.16s ease;
}
.shi-user__btn:hover,
.shi-user__btn[aria-expanded='true'] { background: var(--shi-surface-hover); }

.shi-user__avatar {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: none;
  box-sizing: border-box;
  width: 26px;
  height: 26px;
  border-radius: var(--shi-radius);
  background: var(--shi-primary, #1677ff);
  color: #fff;
  font-size: 12px;
  font-weight: 500;
  line-height: 1;
  user-select: none;
}

.shi-user__name {
  max-width: 110px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.shi-user__avatar--img {
  display: block;
  background: var(--shi-surface-2);
  border: 1px solid var(--shi-border);
  object-fit: cover;
}

.shi-user__caret {
  width: 0;
  height: 0;
  margin-left: 1px;
  border-left: 3px solid transparent;
  border-right: 3px solid transparent;
  border-top: 4px solid var(--shi-text-muted);
}

.shi-user__menu {
  position: absolute;
  top: calc(100% + 6px);
  right: 0;
  z-index: 1000;
  width: 236px;
  padding: 4px;
  background: var(--shi-surface);
  border: 1px solid var(--shi-border);
  border-radius: var(--shi-radius);
  box-shadow: var(--shi-shadow-md);
}

.shi-user__head {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 10px 11px;
}

.shi-user__avatar--lg {
  width: 36px;
  height: 36px;
  border-radius: var(--shi-radius-lg);
  font-size: 15px;
}

.shi-user__identity { min-width: 0; }

.shi-user__name-lg {
  max-width: 160px;
  overflow: hidden;
  color: var(--shi-text);
  font-size: 14px;
  font-weight: 600;
  line-height: 1.35;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.shi-user__meta {
  margin-top: 2px;
  overflow: hidden;
  color: var(--shi-text-muted);
  font-size: 12px;
  line-height: 1.3;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.shi-user__sep {
  height: 1px;
  margin: 2px 6px;
  background: var(--shi-divider);
}

.shi-user__items { padding: 2px 0; }

.shi-user__item {
  display: block;
  width: 100%;
  height: 34px;
  padding: 0 10px;
  border: none;
  border-radius: var(--shi-radius-sm);
  background: transparent;
  color: var(--shi-text);
  font-size: 13px;
  line-height: 34px;
  text-align: left;
  cursor: pointer;
  transition: background-color 0.16s ease, color 0.16s ease;
}
.shi-user__item:hover { background: var(--shi-surface-hover); }

.shi-user__item--danger:hover {
  background: color-mix(in srgb, #ef4444 10%, transparent);
  color: #ef4444;
}

.user-pop-enter-active,
.user-pop-leave-active { transition: opacity 0.14s ease, transform 0.14s ease; }
.user-pop-enter-from,
.user-pop-leave-to { opacity: 0; transform: translateY(-3px); }
</style>
