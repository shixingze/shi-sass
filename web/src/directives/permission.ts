import type { Directive } from 'vue'
import { useAuthStore } from '@/stores/auth'

/**
 * v-permission="'system:dept:create'" 或 v-permission="['a', 'b']"(满足任一即可见)。
 * 仅用于体验优化——没有权限时隐藏元素;真正的访问控制在服务端。
 */
export function createPermissionDirective(auth: ReturnType<typeof useAuthStore>): Directive<HTMLElement, string | string[]> {
  const apply = (el: HTMLElement, value: string | string[]) => {
    const required = Array.isArray(value) ? value : [value]
    const allowed = required.some((p) => auth.has(p))
    el.style.display = allowed ? '' : 'none'
  }
  return {
    mounted: (el, binding) => apply(el, binding.value),
    updated: (el, binding) => apply(el, binding.value),
  }
}

/** 在脚本里判断权限。 */
export function usePermission() {
  const auth = useAuthStore()
  return { has: (permission: string) => auth.has(permission) }
}
