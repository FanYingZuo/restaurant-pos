import { describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../shared/api/errors'
import { createClockFlow, formatMinutes, formatTime, type ClockResult } from './clock'

const PIN = '1234'

const result = (nextAction: ClockResult['nextAction']): ClockResult => ({
  employeeId: 1,
  employeeName: '測試員工',
  state: 'COMPLETE',
  nextAction,
  warnings: [],
  todayShifts: [],
  todayTotalMinutes: 0,
})

const serverError = (code: string) => new ApiError('server', code, 409, 'trace-clock')

function setup(responses: (ClockResult | Error)[]) {
  const request = vi.fn(async (_method: string, _path: string, _options: { body: unknown }) => {
    const next = responses.shift()!
    if (next instanceof Error) throw next
    return next
  })
  return { flow: createClockFlow({ request } as never), request }
}

describe('打卡流程', () => {
  it('輸入 PIN 只查詢不打卡', async () => {
    const { flow, request } = setup([result('CLOCK_IN')])
    await flow.lookup(PIN)
    expect(request.mock.calls).toEqual([['POST', '/api/staff/clock-status', { body: { pin: PIN } }]])
    expect(flow.state.value.result?.nextAction).toBe('CLOCK_IN')
  })

  it.each([
    ['CLOCK_IN', '/api/staff/clock-in'],
    ['CLOCK_OUT', '/api/staff/clock-out'],
  ] as const)('%s 用同一組 PIN 打卡（兩個按鈕都可按）', async (action, path) => {
    const { flow, request } = setup([result('CLOCK_IN'), result('CLOCK_OUT')])
    await flow.lookup(PIN)
    await flow.punch(action)
    expect(request.mock.calls[1]).toEqual(['POST', path, { body: { pin: PIN } }])
    expect(flow.state.value.done).toBe(action)
    expect(flow.state.value.result?.nextAction).toBe('CLOCK_OUT')
  })

  it('PIN 錯誤時不保留任何資料', async () => {
    const { flow, request } = setup([serverError('INVALID_PIN')])
    await flow.lookup(PIN)
    expect(flow.state.value.result).toBeNull()
    expect(flow.state.value.failure).toEqual({ message: 'PIN 錯誤', requestId: 'trace-clock' })
    await flow.punch('CLOCK_IN')
    expect(request).toHaveBeenCalledTimes(1)
  })

  it.each(['INVALID_PIN', 'PIN_LOCKED'])('查詢成功後打卡遇到 %s：清掉畫面資料與記住的 PIN', async (code) => {
    const { flow, request } = setup([result('CLOCK_IN'), serverError(code)])
    await flow.lookup(PIN)
    await flow.punch('CLOCK_IN')
    expect(flow.state.value.result).toBeNull()
    await flow.punch('CLOCK_IN')
    expect(request).toHaveBeenCalledTimes(2)
  })

  it.each(['ALREADY_CLOCKED_IN', 'CLOCK_TOO_FAST'])('%s 保留目前畫面並顯示提示', async (code) => {
    const { flow } = setup([result('CLOCK_OUT'), serverError(code)])
    await flow.lookup(PIN)
    await flow.punch('CLOCK_IN')
    expect(flow.state.value.result).not.toBeNull()
    expect(flow.state.value.failure?.requestId).toBe('trace-clock')
    expect(flow.state.value.done).toBeNull()
  })

  it('完成後清除 PIN，不能再打卡', async () => {
    const { flow, request } = setup([result('CLOCK_IN')])
    await flow.lookup(PIN)
    flow.reset()
    await flow.punch('CLOCK_IN')
    expect(request).toHaveBeenCalledTimes(1)
    expect(flow.state.value.result).toBeNull()
    expect(JSON.stringify(flow.state.value)).not.toContain(PIN)
  })

  it('處理中不重複送出', async () => {
    let respond!: (value: ClockResult) => void
    const request = vi.fn(() => new Promise<ClockResult>((resolve) => (respond = resolve)))
    const flow = createClockFlow({ request } as never)
    const first = flow.lookup(PIN)
    await flow.lookup(PIN)
    expect(request).toHaveBeenCalledTimes(1)
    respond(result('CLOCK_IN'))
    await first
  })

  it('分鐘與台北時間的顯示', () => {
    expect(formatMinutes(0)).toBe('0 分')
    expect(formatMinutes(59)).toBe('59 分')
    expect(formatMinutes(480)).toBe('8 小時 0 分')
    expect(formatTime('2026-12-01T01:05:00Z')).toBe('09:05')
    expect(formatTime('2026-12-01T16:00:00Z')).toBe('00:00')
    expect(formatTime(null)).toBe('—')
  })
})
