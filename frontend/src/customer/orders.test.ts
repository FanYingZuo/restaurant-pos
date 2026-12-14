import { describe, expect, it, vi } from 'vitest'
import { ApiError } from '../shared/api/errors'
import { createOrdersFlow, ITEM_STATUS_LABELS, modifierText, orderTime, type CustomerOrder } from './orders'

const order = (batchNo: number, over: Partial<CustomerOrder> = {}): CustomerOrder => ({
  batchNo,
  submittedAt: '2026-12-15T04:05:00Z',
  note: '',
  items: [{ name: '牛肉麵', quantity: 1, modifiers: [], note: '', status: 'PENDING' }],
  ...over,
})

describe('本桌訂單', () => {
  it('載入本桌所有正式單，新的在上', async () => {
    const request = vi.fn(async () => ({ orders: [order(1), order(3), order(2)] }))
    const flow = createOrdersFlow({ request } as never, 12)
    await flow.load()
    expect(request).toHaveBeenCalledWith('GET', '/api/customer/sessions/12/orders')
    expect(flow.state.value.orders.map((o) => o.batchNo)).toEqual([3, 2, 1])
    expect(flow.state.value.loaded).toBe(true)
  })

  it('載入失敗時保留上次的訂單並顯示原因', async () => {
    let fail = false
    const request = vi.fn(async () => {
      if (fail) throw new ApiError('network', null, null, '')
      return { orders: [order(1)] }
    })
    const flow = createOrdersFlow({ request } as never, 12)
    await flow.load()
    fail = true
    await flow.load()
    expect(flow.state.value.orders).toEqual([order(1)])
    expect(flow.state.value.failure).not.toBeNull()
  })

  it('連結無效時通知頁面', async () => {
    const error = new ApiError('server', 'SESSION_TOKEN_INVALID', 401, 'trace-z')
    const onRejected = vi.fn()
    const flow = createOrdersFlow({ request: vi.fn(async () => Promise.reject(error)) } as never, 12, onRejected)
    await flow.load()
    expect(onRejected).toHaveBeenCalledWith(error)
    expect(flow.state.value.failure?.message).toBe('連結無效，請洽服務人員')
  })

  it('載入中又要求重新載入時，等這次結束再載入一次（不並行）', async () => {
    const answers = [{ orders: [order(1)] }, { orders: [order(1), order(2)] }]
    const resolvers: (() => void)[] = []
    const request = vi.fn(
      () => new Promise((resolve) => resolvers.push(() => resolve(answers[resolvers.length - 1]))),
    )
    const flow = createOrdersFlow({ request } as never, 12)
    const first = flow.load()
    const second = flow.load()
    expect(request).toHaveBeenCalledTimes(1)
    resolvers[0]()
    await vi.waitFor(() => expect(request).toHaveBeenCalledTimes(2))
    resolvers[1]()
    await Promise.all([first, second])
    expect(flow.state.value.orders.map((o) => o.batchNo)).toEqual([2, 1])
  })

  it('品項狀態文字；已取消標示「已取消」', () => {
    expect(ITEM_STATUS_LABELS).toEqual({ PENDING: '待處理', IN_PROGRESS: '製作中', DONE: '已完成', CANCELLED: '已取消' })
  })

  it('送單時間以台北時間顯示', () => {
    expect(orderTime('2026-12-15T04:05:00Z')).toBe('12:05')
    expect(orderTime('not-a-time')).toBe('')
  })

  it('選項文字', () => {
    expect(modifierText([{ name: '加蛋', quantity: 2 }, { name: '小辣', quantity: 1 }])).toBe('加蛋×2、小辣')
    expect(modifierText([])).toBe('')
  })
})
