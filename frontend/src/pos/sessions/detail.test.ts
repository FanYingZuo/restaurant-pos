import { describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../shared/api/errors'
import type { SessionSummary } from '../types'
import {
  CANCEL_REASONS,
  canCancelOrder,
  canCancelSession,
  canChangeItem,
  changeBlockedReason,
  createDetailFlow,
  type Order,
  type OrderItem,
} from './detail'

const session = (extra: Partial<SessionSummary> = {}) =>
  ({ id: 7, status: 'OPEN', checkoutInProgress: false, pendingRecheckout: false, ...extra }) as SessionSummary
const item = (status: OrderItem['status'], id = 31) => ({ id, status, version: 4 }) as OrderItem
const order = (items: OrderItem[], status: Order['status'] = 'SUBMITTED') =>
  ({ id: 21, version: 2, status, items }) as Order

describe('可用的操作', () => {
  it.each([
    ['PENDING', true],
    ['IN_PROGRESS', true],
    ['DONE', false],
    ['CANCELLED', false],
  ] as const)('%s 品項可否修改或取消：%s', (status, expected) => {
    expect(canChangeItem(item(status))).toBe(expected)
  })

  it('整單：有已完成品項或全部已取消就不能取消', () => {
    expect(canCancelOrder(order([item('PENDING'), item('CANCELLED')]))).toBe(true)
    expect(canCancelOrder(order([item('PENDING'), item('DONE')]))).toBe(false)
    expect(canCancelOrder(order([item('CANCELLED')], 'CANCELLED'))).toBe(false)
  })

  it('取消開桌：只要有未取消的正式單品項就不行', () => {
    expect(canCancelSession([])).toBe(true)
    expect(canCancelSession([order([item('CANCELLED')])])).toBe(true)
    expect(canCancelSession([order([item('CANCELLED'), item('DONE')])])).toBe(false)
  })

  it.each([
    [session(), null],
    [session({ checkoutInProgress: true }), '結帳中，暫停點餐與修改'],
    [session({ pendingRecheckout: true }), '待重新結帳，只能進行結帳相關操作'],
    [session({ status: 'CANCELLED' }), '此用餐紀錄已不在使用中'],
  ])('停用原因', (value, reason) => {
    expect(changeBlockedReason(value)).toBe(reason)
  })
})

type Options = { body?: unknown }

function setup(fail?: (method: string, path: string) => Error | undefined) {
  const calls: { method: string; path: string; body?: unknown }[] = []
  const request = vi.fn(async (method: string, path: string, options: Options = {}) => {
    calls.push({ method, path, body: options.body })
    const error = fail?.(method, path)
    if (error) throw error
    if (path === '/api/pos/menu') return { categories: [] }
    return { session: session(), draft: null, orders: [], subtotal: 0 }
  })
  const flow = createDetailFlow({ request } as never, 7)
  const writes = () => calls.filter((c) => c.method !== 'GET')
  return { flow, calls, writes }
}

const serverError = (code: string) => new ApiError('server', code, 409, 'trace-detail')

describe('用餐詳情操作', () => {
  it('修改品項與訂單備註帶預期版本', async () => {
    const { flow, writes } = setup()
    await flow.load()
    await flow.modifyItem(item('PENDING'), { menuItemId: 5, quantity: 2, modifiers: [], note: 'x' })
    await flow.updateNote(order([]), '  先上湯 ')
    expect(writes()).toEqual([
      {
        method: 'PATCH',
        path: '/api/pos/order-items/31',
        body: { expectedVersion: 4, quantity: 2, modifiers: [], note: 'x' },
      },
      { method: 'PATCH', path: '/api/pos/orders/21/note', body: { expectedVersion: 2, note: '先上湯' } },
    ])
  })

  it('取消理由的選項', () => {
    expect(CANCEL_REASONS).toEqual(['客人取消', '抱怨補償'])
  })

  it('取消、服務費、人數送出的內容不含 PIN', async () => {
    const { flow, writes } = setup()
    await flow.cancelItem(31, '客人取消')
    await flow.cancelOrder(21, '抱怨補償')
    await flow.cancelSession() // 卡 16.3：取消開桌不用理由
    await flow.setServiceCharge(false)
    await flow.setGuestCount(3)
    // toStrictEqual：取消開桌的內容不能有 reason 鍵（連 undefined 都不行）
    expect(writes()).toStrictEqual([
      { method: 'POST', path: '/api/pos/order-items/31/cancel', body: { reason: '客人取消' } },
      { method: 'POST', path: '/api/pos/orders/21/cancel', body: { reason: '抱怨補償' } },
      { method: 'POST', path: '/api/pos/sessions/7/cancel', body: {} },
      { method: 'PUT', path: '/api/pos/sessions/7/service-charge', body: { enabled: false } },
      { method: 'PATCH', path: '/api/pos/sessions/7/guest-count', body: { guestCount: 3 } },
    ])
  })

  it('成功後重新載入', async () => {
    const { flow, calls } = setup()
    await expect(flow.setGuestCount(3)).resolves.toBe('done')
    expect(calls.at(-1)?.method).toBe('GET')
  })

  it.each(['CONCURRENT_MODIFICATION', 'ORDER_ITEM_ALREADY_READY', 'SESSION_HAS_SUBMITTED_ORDERS'])(
    '%s 顯示錯誤並重新載入',
    async (code) => {
      const { flow, calls } = setup((method) => (method === 'PATCH' ? serverError(code) : undefined))
      await expect(flow.setGuestCount(3)).resolves.toBe('failed')
      expect(flow.state.value.failure?.requestId).toBe('trace-detail')
      expect(calls.at(-1)?.method).toBe('GET')
    },
  )

  it('寫入成功但重新載入失敗仍視為成功', async () => {
    let written = false
    const { flow } = setup((method) => {
      if (method !== 'GET') written = true
      else if (written) return new ApiError('network', null, null, 'trace-reload')
      return undefined
    })
    await expect(flow.setGuestCount(3)).resolves.toBe('done')
    expect(flow.state.value.failure?.requestId).toBe('trace-reload')
  })

  it('一次只做一個操作', async () => {
    const { flow, writes } = setup()
    const first = flow.setGuestCount(3)
    await expect(flow.setGuestCount(4)).resolves.toBe('busy')
    await first
    expect(writes()).toHaveLength(1)
  })
})
