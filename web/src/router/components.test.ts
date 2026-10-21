import { describe, expect, it } from 'vitest'
import { hasView, normalizeViewPath, resolveView, viewPaths } from './components'

/**
 * 菜单的 component 就是 views 下的真实文件路径(去掉 .vue),这里锁住解析规则和越权边界。
 */
describe('menu component paths', () => {
  it('points at the real file under views', () => {
    expect(hasView('system/user/index')).toBe(true)
    expect(hasView('audit/login-log/index')).toBe(true)
    // 内置页面也在这棵树里,但不会被业务菜单用到
    expect(viewPaths()).toEqual(expect.arrayContaining(['system/user/index', 'system/menu/index', 'audit/operate-log/index']))
  })

  it('tolerates the shapes an admin may type in', () => {
    for (const input of ['system/user/index', ' system/user/index ', '/system/user/index', 'system/user/index.vue']) {
      expect(normalizeViewPath(input)).toBe('system/user/index')
      expect(hasView(input)).toBe(true)
    }
  })

  it('rejects paths that try to escape views', () => {
    for (const input of ['', '   ', '../views/system/user/index', 'system/../../user/index', 'system//user/index', 'system/user/..']) {
      expect(normalizeViewPath(input)).toBeNull()
      expect(hasView(input)).toBe(false)
    }
  })

  it('returns nothing for pages that do not exist yet', () => {
    expect(resolveView('system/user/list')).toBeUndefined()
    expect(hasView('hr/org/index')).toBe(false)
  })
})
