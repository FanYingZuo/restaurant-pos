import { describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../shared/api/errors'
import type { ShiftRecord } from '../reports/reports'
import { clockHistoryPath, createShiftsFlow, shiftChanges, type ClockHistory } from './shifts'

const missingOut: ShiftRecord = {
  shiftId: 31,
  businessDate: '2026-12-14',
  clockInAt: '2026-12-14T01:00:00Z',
  clockOutAt: null,
  minutes: null,
  state: 'MISSING_CLOCK_OUT',
  corrected: false,
  employeeId: 2,
  employeeName: '員工乙',
}
const history: ClockHistory = {
  days: 7,
  fromBusinessDate: '2026-12-09',
  toBusinessDate: '2026-12-15',
  shifts: [missingOut],
}

describe('出勤更正的輸入', () => {
  it('打卡歷史路徑：可不指定員工，天數必帶', () => {
    expect(clockHistoryPath({ employeeId: null, days: 7 })).toBe('/api/staff/clock-history?days=7')
    expect(clockHistoryPath({ employeeId: 2, days: 31 })).toBe('/api/staff/clock-history?employeeId=2&days=31')
  })

  it('只送有改的時間（台北時間換成 UTC）', () => {
    expect(shiftChanges(missingOut, { clockIn: '2026-12-14T09:00', clockOut: '2026-12-14T18:30' })).toEqual({
      clockOutAt: '2026-12-14T10:30:00.000Z',
    })
    expect(shiftChanges(missingOut, { clockIn: '2026-12-14T08:30', clockOut: '' })).toEqual({
      clockInAt: '2026-12-14T00:30:00.000Z',
    })
  })

  it('沒改、或有欄位格式不對時回 null', () => {
    expect(shiftChanges(missingOut, { clockIn: '2026-12-14T09:00', clockOut: '' })).toBeNull()
    expect(shiftChanges(missingOut, { clockIn: '2026-12-14T09:00', clockOut: 'abc' })).toBeNull()
  })

  it('原本的時間有秒數、輸入沒改時不算修改', () => {
    const withSeconds = { ...missingOut, clockInAt: '2026-12-14T01:00:30Z' }
    expect(shiftChanges(withSeconds, { clockIn: '2026-12-14T09:00', clockOut: '' })).toBeNull()
  })
})

describe('出勤更正流程', () => {
  it('查詢打卡歷史', async () => {
    const request = vi.fn(async (_method: string, _path: string) => history)
    const flow = createShiftsFlow({ request } as never)
    await flow.load({ employeeId: null, days: 7 })
    expect(request.mock.calls).toEqual([['GET', '/api/staff/clock-history?days=7']])
    expect(flow.state.value.history).toEqual(history)
  })

  it('更正班次送出修改的時間與理由，成功後用同一條件重新查詢', async () => {
    const request = vi.fn(async (method: string, _path: string, _options?: unknown) =>
      method === 'GET' ? history : missingOut,
    )
    const flow = createShiftsFlow({ request } as never)
    await flow.load({ employeeId: 2, days: 7 })
    await expect(flow.correct(31, { clockOutAt: '2026-12-14T10:30:00.000Z' }, ' 忘記打下班卡 ')).resolves.toBe('done')
    expect(request.mock.calls.slice(1)).toEqual([
      [
        'PATCH',
        '/api/staff/shifts/31',
        { body: { clockOutAt: '2026-12-14T10:30:00.000Z', reason: '忘記打下班卡' } },
      ],
      ['GET', '/api/staff/clock-history?employeeId=2&days=7'],
    ])
  })

  it('新增完整班次送出員工、上下班時間與理由', async () => {
    const request = vi.fn(async (method: string, _path: string, _options?: unknown) =>
      method === 'GET' ? history : missingOut,
    )
    const flow = createShiftsFlow({ request } as never)
    await flow.load({ employeeId: null, days: 2 })
    const shift = { employeeId: 2, clockInAt: '2026-12-14T01:00:00.000Z', clockOutAt: '2026-12-14T09:00:00.000Z' }
    await expect(flow.create(shift, '補登整天班次')).resolves.toBe('done')
    expect(request.mock.calls[1]).toEqual(['POST', '/api/staff/shifts', { body: { ...shift, reason: '補登整天班次' } }])
    expect(request.mock.calls[2]).toEqual(['GET', '/api/staff/clock-history?days=2'])
  })

  it('理由空白不送出', async () => {
    const request = vi.fn()
    const flow = createShiftsFlow({ request } as never)
    await expect(flow.correct(31, { clockOutAt: '2026-12-14T10:30:00.000Z' }, '   ')).resolves.toBe('failed')
    expect(request).not.toHaveBeenCalled()
    expect(flow.state.value.failure?.message).toBe('請填寫更正理由')
  })

  it.each([
    ['SHIFT_CORRECTION_TOO_OLD', 400, '超過可更正的期限'],
    ['SHIFT_CORRECTION_SELF', 403, '不可更正自己的出勤'],
    ['SHIFT_CORRECTION_INVALID', 400, '出勤更正內容不合法'],
  ])('更正被拒（%s）顯示原因', async (code, status, message) => {
    const request = vi.fn(async () => {
      throw new ApiError('server', code, status, 'trace-x')
    })
    const flow = createShiftsFlow({ request } as never)
    await expect(flow.correct(31, { clockOutAt: '2026-12-14T10:30:00.000Z' }, '補打卡')).resolves.toBe('failed')
    expect(flow.state.value.failure?.message).toBe(message)
  })

  it('clear 清掉錯誤訊息（開新表單時用）', async () => {
    const request = vi.fn()
    const flow = createShiftsFlow({ request } as never)
    await flow.correct(31, { clockOutAt: '2026-12-14T10:30:00.000Z' }, '')
    expect(flow.state.value.failure).not.toBeNull()
    flow.clear()
    expect(flow.state.value.failure).toBeNull()
  })
})
