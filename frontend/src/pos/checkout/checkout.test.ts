import { describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../shared/api/errors'
import { createKeyKeeper } from '../../shared/api/requestKey'
import { createCheckoutFlow, parseAmount, type Checkout } from './checkout'

const PIN = '1234'

const bill = (extra: Partial<Checkout> = {}): Checkout =>
  ({ id: 5, sessionId: 7, status: 'IN_PROGRESS', total: 440, unpaid: 440, payments: [], ...extra }) as Checkout

const serverError = (code: string) => new ApiError('server', code, 409, 'trace-pay')
const offline = () => new ApiError('network', null, null, 'trace-pay')

type Options = { body?: Record<string, unknown> }

/** 假後端：inProgress 表示用餐紀錄是否結帳中；server 是伺服器上的帳單。 */
function setup(initial: { inProgress?: boolean; pending?: boolean } = {}) {
  const backend = {
    inProgress: initial.inProgress ?? true,
    status: 'OPEN',
    server: bill(),
    fail: undefined as undefined | ((method: string, path: string) => Error | undefined),
    onPay: undefined as undefined | (() => void),
  }
  const calls: { method: string; path: string; body?: Record<string, unknown> }[] = []
  const request = vi.fn(async (method: string, path: string, options: Options = {}) => {
    calls.push({ method, path, body: options.body })
    if (path.endsWith('/payments')) backend.onPay?.()
    const error = backend.fail?.(method, path)
    if (error) throw error
    if (path === '/api/pos/sessions/7') {
      return {
        session: {
          id: 7,
          status: backend.status,
          checkoutInProgress: backend.inProgress,
          pendingRecheckout: initial.pending ?? false,
        },
      }
    }
    if (path === '/api/pos/payment-methods') {
      return [
        { code: 'CASH', name: '現金', enabled: true },
        { code: 'OFF', name: '停用', enabled: false },
      ]
    }
    if (path.endsWith('/receipt')) return { text: '收據內容' }
    if (path.endsWith('/payments')) return { ...backend.server, status: 'COMPLETED', unpaid: 0 }
    if (path.endsWith('/abandon')) return { ...backend.server, status: 'ABANDONED' }
    if (path.endsWith('/void')) return { ...backend.server, status: 'VOIDED' }
    return backend.server
  })
  const flow = createCheckoutFlow({ request } as never, 7, createKeyKeeper())
  const sent = (suffix: string) => calls.filter((c) => c.method !== 'GET' && c.path.endsWith(suffix))
  return { flow, backend, calls, sent }
}

describe('實收金額', () => {
  it.each([
    ['500', 500],
    [' 1 ', 1],
    ['0', null],
    ['-5', null],
    ['100.5', null],
    ['1e3', null],
    ['', null],
    ['一百', null],
    ['12345678901', null],
  ])('"%s" → %s', (raw, expected) => {
    expect(parseAmount(raw)).toBe(expected)
  })
})

describe('進入結帳畫面', () => {
  it('未在結帳中時不會自動開始結帳', async () => {
    const { flow, sent } = setup({ inProgress: false })
    await flow.load()
    expect(sent('/checkout')).toHaveLength(0)
    expect(flow.state.value.bill).toBeNull()
    expect(flow.state.value.methods.map((m) => m.code)).toEqual(['CASH'])
  })

  it('已在結帳中就取回原帳單', async () => {
    const { flow, sent } = setup()
    await flow.load()
    expect(sent('/checkout')).toHaveLength(1)
    expect(flow.state.value.bill?.id).toBe(5)
  })

  it('按開始結帳才建立帳單', async () => {
    const { flow } = setup({ inProgress: false })
    await flow.load()
    await expect(flow.start()).resolves.toBe('done')
    expect(flow.state.value.bill?.id).toBe(5)
  })

  it('草稿還有品項時的提示', async () => {
    const { flow, backend } = setup({ inProgress: false })
    await flow.load()
    backend.fail = (_m, path) => (path.endsWith('/checkout') ? serverError('UNSENT_ITEMS_EXIST') : undefined)
    await flow.start()
    expect(flow.state.value.failure?.message).toBe('草稿尚有品項，請先送出或清空')
    expect(flow.state.value.bill).toBeNull()
  })
})

describe('付款', () => {
  it('只送付款鍵、方式與實收；付清後載入收據', async () => {
    const { flow, sent, calls } = setup()
    await flow.load()
    await expect(flow.pay('CASH', 500)).resolves.toBe('done')
    expect(Object.keys(sent('/payments')[0].body!).sort()).toEqual(['methodCode', 'paymentKey', 'receivedAmount'])
    expect(sent('/payments')[0].body).toMatchObject({ methodCode: 'CASH', receivedAmount: 500 })
    expect(flow.state.value.bill?.status).toBe('COMPLETED')
    expect(flow.state.value.receipt).toBe('收據內容')
    expect(calls.at(-1)?.path).toBe('/api/pos/checkouts/5/receipt')
  })

  it('結果不明且帳單沒有新紀錄：重送沿用付款鍵', async () => {
    const { flow, backend, sent } = setup()
    await flow.load()
    backend.fail = (_m, path) => (path.endsWith('/payments') ? offline() : undefined)
    await flow.pay('CASH', 200)
    await flow.pay('CASH', 200)
    const keys = sent('/payments').map((c) => c.body!.paymentKey)
    expect(keys[1]).toBe(keys[0])
  })

  it('結果不明但帳單查到新付款紀錄：下一筆用新鍵，相同金額不會被吞掉', async () => {
    const { flow, backend, sent } = setup()
    await flow.load()
    backend.onPay = () => (backend.server = bill({ payments: [{ id: 1 }] as never, unpaid: 240 }))
    backend.fail = (_m, path) => (path.endsWith('/payments') ? offline() : undefined)
    await flow.pay('CASH', 200)
    expect(flow.state.value.bill?.payments).toHaveLength(1)
    backend.onPay = undefined
    backend.fail = undefined
    await flow.pay('CASH', 200)
    const keys = sent('/payments').map((c) => c.body!.paymentKey)
    expect(keys[1]).not.toBe(keys[0])
  })

  it('付款成功但回應遺失、帳單已結清：保留帳單，重送同一鍵確認結果', async () => {
    const { flow, backend, sent } = setup()
    await flow.load()
    backend.onPay = () => {
      backend.inProgress = false
      backend.status = 'CLOSED'
    }
    backend.fail = (_m, path) => (path.endsWith('/payments') ? offline() : undefined)
    await flow.pay('CASH', 500)
    expect(flow.state.value.bill?.id).toBe(5)
    expect(flow.state.value.notice).toMatch(/相同金額再按一次/)
    backend.onPay = undefined
    backend.fail = undefined
    await flow.pay('CASH', 500)
    const keys = sent('/payments').map((c) => c.body!.paymentKey)
    expect(keys[1]).toBe(keys[0])
    expect(sent('/checkout')).toHaveLength(1)
    expect(flow.state.value.bill?.status).toBe('COMPLETED')
  })

  it('被明確拒絕時不叫使用者再按一次確認', async () => {
    const { flow, backend } = setup()
    await flow.load()
    backend.onPay = () => (backend.inProgress = false)
    backend.fail = (_m, path) => (path.endsWith('/payments') ? serverError('CHECKOUT_NOT_IN_PROGRESS') : undefined)
    await flow.pay('CASH', 440)
    expect(flow.state.value.notice).toBe('')
    expect(flow.state.value.bill).toBeNull()
    expect(flow.state.value.failure?.message).toBe('帳單不在結帳中')
  })

  it('PAYMENT_FAILED 重新載入帳單，下一次用新鍵', async () => {
    const { flow, backend, sent } = setup()
    await flow.load()
    backend.onPay = () => (backend.server = bill({ payments: [{ id: 1, status: 'FAILED' }] as never }))
    backend.fail = (_m, path) => (path.endsWith('/payments') ? serverError('PAYMENT_FAILED') : undefined)
    await flow.pay('CASH', 200)
    expect(flow.state.value.bill?.payments).toHaveLength(1)
    await flow.pay('CASH', 200)
    const keys = sent('/payments').map((c) => c.body!.paymentKey)
    expect(keys[1]).not.toBe(keys[0])
  })

  it('付款鍵衝突提示先查看付款紀錄', async () => {
    const { flow, backend } = setup()
    await flow.load()
    backend.fail = (_m, path) => (path.endsWith('/payments') ? serverError('PAYMENT_IDEMPOTENCY_CONFLICT') : undefined)
    await flow.pay('CASH', 200)
    expect(flow.state.value.failure?.message).toBe('請先查看付款紀錄，再重新操作')
  })

  it('處理中不重複付款', async () => {
    const { flow, sent } = setup()
    await flow.load()
    const first = flow.pay('CASH', 440)
    await expect(flow.pay('CASH', 440)).resolves.toBe('busy')
    await first
    expect(sent('/payments')).toHaveLength(1)
  })
})

describe('退回、放棄、作廢、結束不收費', () => {
  it('退回付款帶 PIN 與理由，狀態中不留 PIN', async () => {
    const { flow, sent } = setup()
    await flow.load()
    await expect(flow.refund(9, PIN, ' 收錯 ')).resolves.toBe('done')
    expect(sent('/refund')[0]).toMatchObject({
      path: '/api/pos/checkouts/5/payments/9/refund',
      body: { pin: PIN, reason: '收錯' },
    })
    expect(JSON.stringify(flow.state.value)).not.toContain(PIN)
  })

  it('PIN 錯誤可重新輸入', async () => {
    const { flow, backend } = setup()
    await flow.load()
    backend.fail = (_m, path) => (path.endsWith('/refund') ? serverError('INVALID_PIN') : undefined)
    await expect(flow.refund(9, PIN, 'x')).resolves.toBe('pin-rejected')
  })

  it('放棄後回到未結帳', async () => {
    const { flow, backend } = setup()
    await flow.load()
    backend.fail = (_m, path) => {
      if (path.endsWith('/abandon')) backend.inProgress = false
      return undefined
    }
    await expect(flow.abandon()).resolves.toBe('done')
    expect(flow.state.value.bill).toBeNull()
    expect(flow.state.value.notice).toBe('已放棄結帳')
  })

  it('有成功付款時不能放棄', async () => {
    const { flow, backend } = setup()
    await flow.load()
    backend.fail = (_m, path) => (path.endsWith('/abandon') ? serverError('CHECKOUT_HAS_PAYMENTS') : undefined)
    await expect(flow.abandon()).resolves.toBe('failed')
    expect(flow.state.value.bill?.id).toBe(5)
  })

  it('作廢後顯示已作廢且不自動開新帳單', async () => {
    const { flow, sent } = setup()
    await flow.load()
    await flow.pay('CASH', 440)
    await expect(flow.voidBill(PIN, '重開')).resolves.toBe('done')
    expect(flow.state.value.bill?.status).toBe('VOIDED')
    expect(sent('/checkout')).toHaveLength(1)
  })

  it('結束不收費', async () => {
    const { flow, sent } = setup({ inProgress: false, pending: true })
    await flow.load()
    await expect(flow.closeWithoutPayment(PIN, '招待')).resolves.toBe('done')
    expect(sent('/close-without-payment')[0].body).toEqual({ pin: PIN, reason: '招待' })
  })
})
