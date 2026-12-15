import { describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../shared/api/errors'
import {
  billsPath,
  billTime,
  CHECKOUT_STATUS_LABELS,
  createBillsFlow,
  newestFirst,
  type CheckoutList,
  type CheckoutSummary,
} from './bills'

const bill = (over: Partial<CheckoutSummary> = {}): CheckoutSummary => ({
  id: 5,
  sessionId: 12,
  tableNo: 'A1',
  billNo: '003',
  status: 'COMPLETED',
  total: 440,
  createdAt: '2026-12-15T05:50:00Z',
  completedAt: '2026-12-15T06:05:00Z',
  voidable: true,
  ...over,
})

const listOf = (...checkouts: CheckoutSummary[]): CheckoutList => ({ businessDate: '2026-12-15', checkouts })

describe('今日帳單的顯示', () => {
  it('狀態文字與合約的四種帳單狀態一致', () => {
    expect(CHECKOUT_STATUS_LABELS).toEqual({
      IN_PROGRESS: '結帳中',
      COMPLETED: '已完成',
      VOIDED: '已作廢',
      ABANDONED: '已放棄',
    })
  })

  it('沒選日期不帶參數（伺服器用今天營業日）；選了日期帶 businessDate', () => {
    expect(billsPath(null)).toBe('/api/pos/checkouts')
    expect(billsPath('')).toBe('/api/pos/checkouts')
    expect(billsPath('  ')).toBe('/api/pos/checkouts')
    expect(billsPath('2026-12-14')).toBe('/api/pos/checkouts?businessDate=2026-12-14')
  })

  it('新的帳單在上，不改動原本的陣列', () => {
    const rows = [bill({ id: 3 }), bill({ id: 9 }), bill({ id: 5 })]
    expect(newestFirst(rows).map((b) => b.id)).toEqual([9, 5, 3])
    expect(rows.map((b) => b.id)).toEqual([3, 9, 5])
  })

  it('完成過的顯示完成時間，其餘顯示開始結帳時間（台北時間）', () => {
    expect(billTime(bill())).toBe('完成 14:05')
    expect(billTime(bill({ status: 'VOIDED' }))).toBe('完成 14:05')
    expect(billTime(bill({ status: 'IN_PROGRESS', completedAt: null, createdAt: '2026-12-15T17:30:00Z' }))).toBe(
      '開始 01:30',
    )
    expect(billTime(bill({ status: 'ABANDONED', completedAt: null }))).toBe('開始 13:50')
  })
})

describe('今日帳單流程', () => {
  it('載入今天與指定營業日的帳單', async () => {
    const request = vi.fn(async () => listOf(bill()))
    const flow = createBillsFlow({ request } as never)
    await flow.load(null)
    expect(request).toHaveBeenLastCalledWith('GET', '/api/pos/checkouts')
    expect(flow.state.value.list?.checkouts).toHaveLength(1)
    await flow.load('2026-12-14')
    expect(request).toHaveBeenLastCalledWith('GET', '/api/pos/checkouts?businessDate=2026-12-14')
  })

  it('載入失敗時清掉舊清單並顯示原因', async () => {
    const error = new ApiError('server', 'VALIDATION_ERROR', 400, 'trace-b')
    let fail = false
    const request = vi.fn(async () => (fail ? Promise.reject(error) : listOf(bill())))
    const flow = createBillsFlow({ request } as never)
    await flow.load(null)
    fail = true
    await flow.load('2026-02-30')
    expect(flow.state.value.list).toBeNull()
    expect(flow.state.value.failure).toEqual({ message: error.message, requestId: 'trace-b' })
  })

  it('收據預覽載入收據文字；再按同一張就收起，不再呼叫', async () => {
    const request = vi.fn(async () => ({ text: '收據內容' }))
    const flow = createBillsFlow({ request } as never)
    await flow.showReceipt(bill())
    expect(request).toHaveBeenCalledWith('GET', '/api/pos/checkouts/5/receipt')
    expect(flow.state.value.receipt).toEqual({ id: 5, text: '收據內容' })
    await flow.showReceipt(bill())
    expect(flow.state.value.receipt).toBeNull()
    expect(request).toHaveBeenCalledTimes(1)
  })

  it('作廢成功：送 PIN 與去空白的理由，提示可回用餐詳情，並以同一個日期重新載入', async () => {
    const request = vi.fn(async (method: string) => (method === 'POST' ? { id: 5, status: 'VOIDED' } : listOf(bill())))
    const flow = createBillsFlow({ request } as never)
    await flow.load('2026-12-15')
    const outcome = await flow.voidBill(bill(), '1234', '  打錯金額 ')
    expect(outcome).toBe('done')
    expect(request).toHaveBeenNthCalledWith(2, 'POST', '/api/pos/checkouts/5/void', {
      body: { pin: '1234', reason: '打錯金額' },
    })
    expect(request).toHaveBeenNthCalledWith(3, 'GET', '/api/pos/checkouts?businessDate=2026-12-15')
    expect(flow.state.value.notice).toBe('帳單 #003（A1）已作廢，用餐紀錄已重新開啟')
    expect(flow.state.value.voided).toEqual({ sessionId: 12, billNo: '003' })
    expect(flow.state.value.failure).toBeNull()
  })

  it.each([
    ['INVALID_PIN', 403],
    ['PIN_LOCKED', 429],
  ])('作廢時 %s：回 pin-rejected，保留對話框，不重新載入', async (code, status) => {
    const error = new ApiError('server', code, status, 'trace-v')
    const request = vi.fn(async (method: string) => (method === 'POST' ? Promise.reject(error) : listOf(bill())))
    const flow = createBillsFlow({ request } as never)
    expect(await flow.voidBill(bill(), '0000', '理由')).toBe('pin-rejected')
    expect(request).toHaveBeenCalledTimes(1)
    expect(flow.state.value.failure?.message).toBe(
      code === 'PIN_LOCKED' ? '本裝置暫時無法輸入 PIN，請約 5 分鐘後再試' : error.message,
    )
  })

  it('作廢被拒（例如不是今天營業日）：顯示原因、重新載入清單，原因不被清掉', async () => {
    const error = new ApiError('server', 'CHECKOUT_VOID_NOT_SAME_DAY', 409, 'trace-w')
    const request = vi.fn(async (method: string) =>
      method === 'POST' ? Promise.reject(error) : listOf(bill({ voidable: false })),
    )
    const flow = createBillsFlow({ request } as never)
    expect(await flow.voidBill(bill(), '1234', '理由')).toBe('failed')
    expect(request).toHaveBeenLastCalledWith('GET', '/api/pos/checkouts')
    expect(flow.state.value.failure).toEqual({ message: error.message, requestId: 'trace-w' })
    expect(flow.state.value.list?.checkouts[0].voidable).toBe(false)
    expect(flow.state.value.voided).toBeNull()
  })

  it('作廢進行中再按不會重複送出', async () => {
    let finish: () => void = () => {}
    const request = vi.fn((method: string) =>
      method === 'POST' ? new Promise((resolve) => (finish = () => resolve({ id: 5 }))) : Promise.resolve(listOf()),
    )
    const flow = createBillsFlow({ request } as never)
    const first = flow.voidBill(bill(), '1234', '理由')
    expect(await flow.voidBill(bill({ id: 6 }), '1234', '理由')).toBe('busy')
    finish()
    expect(await first).toBe('done')
    expect(request.mock.calls.filter(([method]) => method === 'POST')).toHaveLength(1)
  })
})
