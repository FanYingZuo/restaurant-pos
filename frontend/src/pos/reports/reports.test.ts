import { describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../shared/api/errors'
import {
  createDayCloseFlow,
  createLoader,
  createWorkHoursFlow,
  dayClosePreviewPath,
  differenceText,
  employeeOptions,
  formatDateTime,
  parseCash,
  periodText,
  revenuePath,
  workHoursPath,
  type DayCloseInput,
  type DayCloseRecord,
  type DayCloseView,
  type RevenueReport,
  type ShiftRecord,
  type TodayOverview,
  type WorkHoursReport,
  type WorkHoursRow,
} from './reports'

const serverError = (code: string, status = 400) => new ApiError('server', code, status, 'trace-x')

const row = (employeeId: number, employeeName: string): WorkHoursRow => ({
  employeeId,
  employeeName,
  minutes: 480,
  shiftCount: 1,
  includesCorrected: false,
})

const anomaly = (employeeId: number, employeeName: string): ShiftRecord => ({
  shiftId: employeeId * 10,
  businessDate: '2026-12-14',
  clockInAt: '2026-12-14T01:00:00Z',
  clockOutAt: null,
  minutes: null,
  state: 'MISSING_CLOCK_OUT',
  corrected: false,
  employeeId,
  employeeName,
})

const revenueRow = {
  tableCount: 3,
  guestCount: 8,
  revenue: 2200,
  subtotal: 2000,
  serviceCharge: 200,
  voidCount: 0,
  abandonCount: 0,
  refundCount: 0,
  cancelledItemCount: 1,
}

describe('報表路徑與輸入', () => {
  it('營業額報表路徑帶起訖營業日', () => {
    expect(revenuePath('2026-12-01', '2026-12-14')).toBe('/api/pos/reports/revenue?from=2026-12-01&to=2026-12-14')
  })

  it('日結試算路徑帶日期、備用金與實點現金', () => {
    expect(dayClosePreviewPath({ date: '2026-12-14', reserveFund: 3000, countedCash: 5200 })).toBe(
      '/api/pos/reports/day-close/preview?date=2026-12-14&reserveFund=3000&countedCash=5200',
    )
  })

  it('工時報表路徑：沒選員工不帶 employeeId，分組依選擇', () => {
    expect(workHoursPath({ from: '2026-12-01', to: '2026-12-14', groupBy: 'DAY', employeeId: null })).toBe(
      '/api/pos/reports/work-hours?from=2026-12-01&to=2026-12-14&groupBy=DAY',
    )
    expect(workHoursPath({ from: '2026-12-01', to: '2026-12-14', groupBy: 'WEEK', employeeId: 7 })).toBe(
      '/api/pos/reports/work-hours?from=2026-12-01&to=2026-12-14&groupBy=WEEK&employeeId=7',
    )
    expect(workHoursPath({ from: '2026-12-01', to: '2026-12-31', groupBy: 'MONTH', employeeId: null })).toBe(
      '/api/pos/reports/work-hours?from=2026-12-01&to=2026-12-31&groupBy=MONTH',
    )
  })

  it('現金輸入只接受 0 以上、最多 9 位的整數', () => {
    expect(parseCash('0')).toBe(0)
    expect(parseCash('1500')).toBe(1500)
    expect(parseCash(' 20 ')).toBe(20)
    for (const raw of ['', '-1', '1.5', 'abc', '1234567890']) {
      expect(parseCash(raw), raw).toBeNull()
    }
  })

  it('差額文字：多、短、相符', () => {
    expect(differenceText(50)).toBe('多 50')
    expect(differenceText(-30)).toBe('短 30')
    expect(differenceText(0)).toBe('相符')
  })

  it('期間文字：起訖相同只顯示一天', () => {
    expect(periodText({ periodStart: '2026-12-14', periodEnd: '2026-12-14' })).toBe('2026-12-14')
    expect(periodText({ periodStart: '2026-12-08', periodEnd: '2026-12-14' })).toBe('2026-12-08～2026-12-14')
  })

  it('存檔時間以台北時間顯示', () => {
    expect(formatDateTime('2026-12-14T16:30:00Z')).toBe('2026-12-15 00:30')
  })

  it('員工選項取自各期間與異常清單，不重複、依第一次出現的順序', () => {
    const report: WorkHoursReport = {
      groupBy: 'DAY',
      groups: [
        { periodStart: '2026-12-13', periodEnd: '2026-12-13', rows: [row(2, '員工乙'), row(1, '員工甲')] },
        { periodStart: '2026-12-14', periodEnd: '2026-12-14', rows: [row(1, '員工甲'), row(3, '員工丙')] },
      ],
      anomalies: [anomaly(4, '員工丁'), anomaly(2, '員工乙')],
    }
    expect(employeeOptions(report)).toEqual([
      { id: 2, name: '員工乙' },
      { id: 1, name: '員工甲' },
      { id: 3, name: '員工丙' },
      { id: 4, name: '員工丁' },
    ])
  })
})

describe('報表讀取', () => {
  it('今日總覽讀取今天的數字', async () => {
    const overview: TodayOverview = { businessDate: '2026-12-14', revenue: 8800, openTableCount: 3, onDutyCount: 2 }
    const request = vi.fn(async (_method: string, _path: string) => overview)
    const loader = createLoader<TodayOverview>({ request } as never)
    await loader.load('/api/pos/reports/today')
    expect(request.mock.calls).toEqual([['GET', '/api/pos/reports/today']])
    expect(loader.state.value).toEqual({ busy: false, data: overview, failure: null })
  })

  it('日期範圍不合法時顯示提示，並清掉舊的報表', async () => {
    const report: RevenueReport = {
      from: '2026-12-14',
      to: '2026-12-14',
      days: [{ businessDate: '2026-12-14', ...revenueRow }],
      total: revenueRow,
    }
    const request = vi.fn().mockResolvedValueOnce(report).mockRejectedValueOnce(serverError('INVALID_DATE_RANGE'))
    const loader = createLoader<RevenueReport>({ request } as never)
    await loader.load(revenuePath('2026-12-14', '2026-12-14'))
    expect(loader.state.value.data).toEqual(report)

    await loader.load(revenuePath('2026-12-14', '2026-12-01'))
    expect(loader.state.value.data).toBeNull()
    expect(loader.state.value.failure).toEqual({ message: '日期範圍不合法', requestId: 'trace-x' })
  })
})

describe('日結', () => {
  const input: DayCloseInput = { date: '2026-12-14', reserveFund: 3000, countedCash: 5200 }
  const view: DayCloseView = {
    businessDate: '2026-12-14',
    reserveFund: 3000,
    cashReceived: 2150,
    expectedCash: 5150,
    countedCash: 5200,
    difference: 50,
  }
  const record: DayCloseRecord = {
    ...view,
    id: 9,
    closedAt: '2026-12-14T15:00:00Z',
    employeeId: 3,
    employeeName: '員工甲',
  }

  it('試算後改了輸入，試算結果失效，不能存檔', async () => {
    const request = vi.fn(async (_method: string, _path: string) => view)
    const flow = createDayCloseFlow({ request } as never)
    await flow.preview(input)
    expect(request.mock.calls).toEqual([['GET', dayClosePreviewPath(input)]])
    expect(flow.state.value.preview).toEqual({ input, view })
    expect(flow.isCurrent(input)).toBe(true)

    const changed = { ...input, countedCash: 5300 }
    expect(flow.isCurrent(changed)).toBe(false)
    await expect(flow.save(changed, '1234')).resolves.toBe('failed')
    expect(request).toHaveBeenCalledTimes(1)
  })

  it('存檔送出日期、金額與 PIN；畫面狀態不含 PIN', async () => {
    const request = vi.fn(async (method: string, _path: string, _options?: unknown) =>
      method === 'GET' ? view : record,
    )
    const flow = createDayCloseFlow({ request } as never)
    await flow.preview(input)
    await expect(flow.save(input, '1234')).resolves.toBe('done')
    expect(request.mock.calls[1]).toEqual([
      'POST',
      '/api/pos/reports/day-close',
      { body: { date: '2026-12-14', reserveFund: 3000, countedCash: 5200, pin: '1234' } },
    ])
    expect(flow.state.value.record).toEqual(record)
    expect(flow.state.value.failure).toBeNull()
    expect(JSON.stringify(flow.state.value)).not.toContain('1234')
  })

  it.each([
    ['INVALID_PIN', 403, 'PIN 錯誤'],
    ['PIN_LOCKED', 429, '本裝置暫時無法輸入 PIN，請約 5 分鐘後再試'],
  ])('%s：留在 PIN 對話框並提示', async (code, status, message) => {
    const request = vi.fn(async (method: string, _path: string, _options?: unknown) => {
      if (method === 'GET') return view
      throw serverError(code, status)
    })
    const flow = createDayCloseFlow({ request } as never)
    await flow.preview(input)
    await expect(flow.save(input, '1234')).resolves.toBe('pin-rejected')
    expect(flow.state.value.failure?.message).toBe(message)
    expect(flow.isCurrent(input)).toBe(true)
  })

  it.each([
    ['未來日期', serverError('DAY_CLOSE_FUTURE_DATE'), '不可日結未來日期'],
    ['結果不明', new ApiError('network', null, null, 'trace-x'), '存檔結果不明，請重新試算後再存檔'],
  ])('其他錯誤（%s）：結束存檔並顯示原因，要重新試算', async (_label, error, message) => {
    const request = vi.fn(async (method: string, _path: string, _options?: unknown) => {
      if (method === 'GET') return view
      throw error
    })
    const flow = createDayCloseFlow({ request } as never)
    await flow.preview(input)
    await expect(flow.save(input, '1234')).resolves.toBe('failed')
    expect(flow.state.value.failure?.message).toBe(message)
    expect(flow.state.value.record).toBeNull()
    expect(flow.isCurrent(input)).toBe(false)
  })

  it('存檔進行中再按一次，只送出一次', async () => {
    let release: (value: DayCloseRecord) => void = () => {}
    const request = vi.fn((method: string, _path: string, _options?: unknown) =>
      method === 'GET'
        ? Promise.resolve(view)
        : new Promise<DayCloseRecord>((resolve) => {
            release = resolve
          }),
    )
    const flow = createDayCloseFlow({ request } as never)
    await flow.preview(input)
    const first = flow.save(input, '1234')
    await expect(flow.save(input, '1234')).resolves.toBe('busy')
    release(record)
    await expect(first).resolves.toBe('done')
    expect(request.mock.calls.filter((call) => call[0] === 'POST')).toHaveLength(1)
  })
})

describe('工時報表', () => {
  it('篩選員工後，員工選項維持未篩選時的結果', async () => {
    const all: WorkHoursReport = {
      groupBy: 'DAY',
      groups: [{ periodStart: '2026-12-14', periodEnd: '2026-12-14', rows: [row(1, '員工甲'), row(2, '員工乙')] }],
      anomalies: [],
    }
    const one: WorkHoursReport = {
      groupBy: 'DAY',
      groups: [{ periodStart: '2026-12-14', periodEnd: '2026-12-14', rows: [row(1, '員工甲')] }],
      anomalies: [],
    }
    const request = vi.fn().mockResolvedValueOnce(all).mockResolvedValueOnce(one)
    const flow = createWorkHoursFlow({ request } as never)
    const query = { from: '2026-12-14', to: '2026-12-14', groupBy: 'DAY' as const, employeeId: null }
    const options = [
      { id: 1, name: '員工甲' },
      { id: 2, name: '員工乙' },
    ]

    await flow.query(query)
    expect(request.mock.calls[0]).toEqual(['GET', workHoursPath(query)])
    expect(flow.state.value.employees).toEqual(options)

    await flow.query({ ...query, employeeId: 1 })
    expect(request.mock.calls[1]).toEqual(['GET', workHoursPath({ ...query, employeeId: 1 })])
    expect(flow.state.value.report).toEqual(one)
    expect(flow.state.value.employees).toEqual(options)
  })
})
