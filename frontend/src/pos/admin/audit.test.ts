import { describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../shared/api/errors'
import { auditPath, createAuditFlow, type AuditLogPage } from './audit'

const pageOf = (page: number, totalPages: number): AuditLogPage => ({
  page,
  size: 20,
  totalElements: totalPages * 20,
  totalPages,
  content: [],
})
const noFilter = { from: '', to: '', action: '' }

describe('稽核紀錄', () => {
  it('路徑只帶有填的篩選，分頁必帶', () => {
    expect(auditPath(noFilter, 0)).toBe('/api/staff/audit-logs?page=0&size=20')
    expect(auditPath({ from: '2026-12-01', to: '2026-12-15', action: ' SHIFT_CORRECTED ' }, 2)).toBe(
      '/api/staff/audit-logs?from=2026-12-01&to=2026-12-15&action=SHIFT_CORRECTED&page=2&size=20',
    )
  })

  it('預設顯示最後一頁（最新的紀錄）', async () => {
    const request = vi.fn().mockResolvedValueOnce(pageOf(0, 3)).mockResolvedValueOnce(pageOf(2, 3))
    const flow = createAuditFlow({ request } as never)
    await flow.loadLatest(noFilter)
    expect(request.mock.calls).toEqual([
      ['GET', '/api/staff/audit-logs?page=0&size=20'],
      ['GET', '/api/staff/audit-logs?page=2&size=20'],
    ])
    expect(flow.state.value.page?.page).toBe(2)
  })

  it('只有一頁或沒有資料時只查一次', async () => {
    const request = vi.fn().mockResolvedValueOnce(pageOf(0, 1)).mockResolvedValueOnce(pageOf(0, 0))
    const flow = createAuditFlow({ request } as never)
    await flow.loadLatest(noFilter)
    await flow.loadLatest(noFilter)
    expect(request).toHaveBeenCalledTimes(2)
  })

  it('換頁沿用上次的篩選條件', async () => {
    const request = vi.fn().mockResolvedValueOnce(pageOf(0, 1)).mockResolvedValueOnce(pageOf(0, 1))
    const flow = createAuditFlow({ request } as never)
    await flow.loadLatest({ from: '2026-12-01', to: '', action: '' })
    await flow.goTo(0)
    expect(request.mock.calls[1]).toEqual(['GET', '/api/staff/audit-logs?from=2026-12-01&page=0&size=20'])
  })

  it('日期範圍不合法時顯示提示並清掉舊資料', async () => {
    const request = vi
      .fn()
      .mockResolvedValueOnce(pageOf(0, 1))
      .mockRejectedValueOnce(new ApiError('server', 'INVALID_DATE_RANGE', 400, 'trace-x'))
    const flow = createAuditFlow({ request } as never)
    await flow.loadLatest(noFilter)
    await flow.loadLatest({ from: '2026-12-15', to: '2026-12-01', action: '' })
    expect(flow.state.value.page).toBeNull()
    expect(flow.state.value.failure).toEqual({ message: '日期範圍不合法', requestId: 'trace-x' })
  })
})
