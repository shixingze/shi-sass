import {
  api,
  ApiError,
  ErrorCodes,
  type ChangePasswordReq,
  type LoginReq,
  type MeResp,
  type ProfileResp,
  type ProfileUpdateReq,
} from '@/api'
import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { useTabsStore } from './tabs'

/**
 * 登录态。会话本身在 httpOnly Cookie 里(JS 读不到),这里只保存 /auth/me 返回的展示信息;
 * 权限点用于菜单/按钮显隐,服务端对每个请求重新校验。
 */
export const useAuthStore = defineStore('auth', () => {
  const me = ref<MeResp | null>(null)
  /** 是否已向服务端确认过登录状态(应用启动后的第一次导航前加载一次)。 */
  const loaded = ref(false)

  const permissions = computed(() => new Set(me.value?.permissions ?? []))

  async function fetchMe(): Promise<MeResp | null> {
    try {
      me.value = await api.auth.me()
    } catch (error) {
      if (error instanceof ApiError && error.code === ErrorCodes.UNAUTHORIZED) {
        me.value = null
      } else {
        throw error
      }
    } finally {
      loaded.value = true
    }
    return me.value
  }

  let refreshing: Promise<void> | null = null

  /**
   * 服务端重载了当前会话的权限(角色、套餐等被修改)后,重新拉取权限点以刷新菜单与按钮。
   * 并发的多次通知合并为一次请求;失败时保持现有状态(会话失效由 API 客户端的 401 回调处理)。
   */
  function refreshPermissions(): Promise<void> {
    if (!refreshing) {
      refreshing = api.auth
        .me()
        .then((fresh) => {
          me.value = fresh
        })
        .catch(() => undefined)
        .finally(() => {
          refreshing = null
        })
    }
    return refreshing
  }

  async function login(req: LoginReq): Promise<MeResp> {
    // 换账号或换租户登录时,上一个人留下的标签页必须清掉,否则会看到自己无权访问的菜单
    useTabsStore().reset()
    me.value = await api.auth.login(req)
    loaded.value = true
    return me.value
  }

  async function logout(): Promise<void> {
    try {
      await api.auth.logout()
    } finally {
      me.value = null
      useTabsStore().reset()
    }
  }

  async function changePassword(req: ChangePasswordReq): Promise<void> {
    await api.auth.changePassword(req)
    await fetchMe()
  }

  /** 修改个人资料后重新拉取 /auth/me,让顶栏的昵称立即更新。 */
  async function updateProfile(req: ProfileUpdateReq): Promise<ProfileResp> {
    const profile = await api.auth.updateProfile(req)
    await fetchMe()
    return profile
  }

  /** 更换头像后重新拉取 /auth/me,顶栏头像立即更新。 */
  async function uploadAvatar(file: File): Promise<ProfileResp> {
    const profile = await api.auth.uploadAvatar(file)
    await fetchMe()
    return profile
  }

  async function removeAvatar(): Promise<ProfileResp> {
    const profile = await api.auth.removeAvatar()
    await fetchMe()
    return profile
  }

  /** 会话在服务端已失效:清空本地状态,由路由守卫送回登录页。 */
  function clear() {
    me.value = null
    loaded.value = true
    useTabsStore().reset()
  }

  function has(permission: string | undefined): boolean {
    return !permission || permissions.value.has(permission)
  }

  return {
    me, loaded, permissions, fetchMe, refreshPermissions, login, logout, changePassword,
    updateProfile, uploadAvatar, removeAvatar, clear, has,
  }
})
