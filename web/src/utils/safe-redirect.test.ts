import { describe, expect, it } from 'vitest'
import { safeRedirect } from './safe-redirect'

describe('safeRedirect', () => {
  it('keeps same-site paths', () => {
    expect(safeRedirect('/system/depts?x=1')).toBe('/system/depts?x=1')
  })

  it.each(['//evil.com', '/\\evil.com', 'https://evil.com', 'javascript:alert(1)', '/a://b', '/x\r\nSet-Cookie: a=b', '', undefined, 42, null])(
    'rejects %j',
    (value) => {
      expect(safeRedirect(value)).toBe('/')
    },
  )

  it('uses the provided fallback', () => {
    expect(safeRedirect('//evil.com', '/dashboard')).toBe('/dashboard')
  })
})
