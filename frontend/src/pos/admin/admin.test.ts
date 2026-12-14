import { describe, expect, it } from 'vitest'
import { isoToTaipeiInput, taipeiInputToIso } from './admin'

describe('台北時間輸入與 UTC 互轉', () => {
  it('datetime-local 的台北時間轉成 UTC ISO', () => {
    expect(taipeiInputToIso('2026-12-15T09:30')).toBe('2026-12-15T01:30:00.000Z')
    expect(taipeiInputToIso('2026-12-15T03:00')).toBe('2026-12-14T19:00:00.000Z')
    expect(taipeiInputToIso('2026-12-15T09:30:45')).toBe('2026-12-15T01:30:45.000Z')
  })

  it('格式不合或日期不存在回 null', () => {
    for (const raw of ['', 'abc', '2026-12-15', '2026-13-01T00:00', '2026-12-15T25:00', '2026-02-30T10:00']) {
      expect(taipeiInputToIso(raw), raw).toBeNull()
    }
  })

  it('UTC 轉回台北時間的輸入格式；沒有時間回空字串', () => {
    expect(isoToTaipeiInput('2026-12-15T01:30:00Z')).toBe('2026-12-15T09:30')
    expect(isoToTaipeiInput('2026-12-14T19:00:00.000Z')).toBe('2026-12-15T03:00')
    expect(isoToTaipeiInput(null)).toBe('')
  })
})
