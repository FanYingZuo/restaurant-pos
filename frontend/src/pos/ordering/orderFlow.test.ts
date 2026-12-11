import { describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../shared/api/errors'
import { createKeyKeeper } from '../../shared/api/requestKey'
import type { SessionSummary } from '../types'
import { createOrderFlow, orderBlockedReason } from './orderFlow'

const session = (extra: Partial<SessionSummary> = {}) =>
  ({ id: 7, status: 'OPEN', checkoutInProgress: false, pendingRecheckout: false, ...extra }) as SessionSummary

const draftItem = (id: number, lineTotal = 100) => ({ id, lineTotal })
const input = { menuItemId: 5, quantity: 1, modifiers: [], note: '' }
const serverError = (code: string) => new ApiError('server', code, 409, 'trace-order')
const offline = () => new ApiError('network', null, null, 'trace-order')

type Options = { body?: Record<string, unknown> }

function setup(handler: (method: string, path: string, options: Options) => unknown = () => undefined) {
  let draft = [draftItem(1)]
  const calls: { method: string; path: string; body?: Record<string, unknown> }[] = []
  const request = vi.fn(async (method: string, path: string, options: Options = {}) => {
    calls.push({ method, path, body: options.body })
    const custom = await handler(method, path, options)
    if (custom !== undefined) return custom
    if (path === '/api/pos/menu') return { categories: [{ id: 1, name: '麵', active: true, items: [] }] }
    if (path === '/api/pos/sessions/7') return { session: session(), draft: { orderId: 1, items: draft } }
    if (path.endsWith('/submit')) return { orderId: 1, batchNo: 2, itemCount: 1, replayed: false }
    draft = method === 'DELETE' ? [] : [...draft, draftItem(2)]
    return { orderId: 1, items: draft }
  })
  const keeper = createKeyKeeper()
  const flow = createOrderFlow({ request } as never, 7, keeper)
  const submits = () => calls.filter((c) => c.path.endsWith('/submit'))
  return { flow, calls, submits, keeper, request }
}

describe('點餐流程', () => {
  it('載入菜單與草稿', async () => {
    const { flow } = setup()
    await flow.load()
    expect(flow.state.value.categories).toHaveLength(1)
    expect(flow.state.value.items).toEqual([draftItem(1)])
    expect(flow.state.value.session?.id).toBe(7)
  })

  it('新增、整筆取代、刪除都以伺服器回傳的草稿為準', async () => {
    const { flow, calls } = setup()
    await flow.load()
    await expect(flow.add(input)).resolves.toBe(true)
    expect(flow.state.value.items).toHaveLength(2)
    await flow.replace(2, input)
    await flow.remove(2)
    expect(flow.state.value.items).toEqual([])
    expect(calls.slice(2).map((c) => `${c.method} ${c.path}`)).toEqual([
      'POST /api/pos/sessions/7/draft/items',
      'PUT /api/pos/sessions/7/draft/items/2',
      'DELETE /api/pos/sessions/7/draft/items/2',
    ])
  })

  it('送出成功顯示批次並重新載入', async () => {
    const { flow, submits, calls } = setup()
    await flow.load()
    await expect(flow.submit(' 先上湯 ')).resolves.toBe(true)
    expect(submits()[0].body).toMatchObject({ note: '先上湯' })
    expect(submits()[0].body?.requestId).toMatch(/^[A-Za-z0-9_-]{1,64}$/)
    expect(flow.state.value.notice).toBe('已送出第 2 批，共 1 項')
    expect(calls.at(-1)?.path).not.toContain('submit')
  })

  it('重播結果提醒檢查草稿', async () => {
    const { flow } = setup((_m, path) =>
      path.endsWith('/submit') ? { orderId: 1, batchNo: 2, itemCount: 1, replayed: true } : undefined,
    )
    await flow.load()
    await flow.submit('')
    expect(flow.state.value.notice).toMatch(/先前那次已送出.*第 2 批.*草稿/)
  })

  it('斷線後重送沿用同一個請求編號，離開頁面再回來也一樣', async () => {
    let fail = true
    const { flow, submits, keeper, request } = setup((_m, path) => {
      if (path.endsWith('/submit') && fail) throw offline()
      return undefined
    })
    await flow.load()
    await expect(flow.submit('')).resolves.toBe(false)
    fail = false
    const reopened = createOrderFlow({ request } as never, 7, keeper)
    await reopened.load()
    await reopened.submit('')
    expect(submits()[1].body?.requestId).toBe(submits()[0].body?.requestId)
  })

  it('明確拒絕後再送用新的請求編號', async () => {
    const { flow, submits } = setup((_m, path) => {
      if (path.endsWith('/submit')) throw serverError('MENU_ITEM_NOT_SELLABLE')
      return undefined
    })
    await flow.load()
    await flow.submit('')
    await flow.submit('')
    expect(submits()[1].body?.requestId).not.toBe(submits()[0].body?.requestId)
  })

  it.each([
    ['MENU_ITEM_NOT_SELLABLE', '有品項已售完或下架，請移除後再試'],
    ['CHECKOUT_IN_PROGRESS', '結帳中不能點餐'],
    ['EMPTY_DRAFT', '草稿是空的'],
  ])('送出失敗（%s）顯示提示、重新載入且不清空草稿', async (code, message) => {
    const { flow, calls } = setup((_m, path) => {
      if (path.endsWith('/submit')) throw serverError(code)
      return undefined
    })
    await flow.load()
    await flow.submit('')
    expect(flow.state.value.failure).toEqual({ message, requestId: 'trace-order' })
    expect(flow.state.value.items).toEqual([draftItem(1)])
    expect(calls.slice(-2).map((c) => c.path).sort()).toEqual(['/api/pos/menu', '/api/pos/sessions/7'])
  })

  it('重新載入也失敗時保留原錯誤與畫面上的草稿', async () => {
    let down = false
    const { flow } = setup(() => {
      if (down) throw offline()
      return undefined
    })
    await flow.load()
    down = true
    await flow.submit('')
    expect(flow.state.value.items).toEqual([draftItem(1)])
    expect(flow.state.value.failure?.message).toMatch(/連線失敗/)
  })

  it('一次只處理一個操作', async () => {
    let respond!: (value: unknown) => void
    const { flow, calls } = setup((method) =>
      method === 'POST' ? new Promise((resolve) => (respond = resolve)) : undefined,
    )
    await flow.load()
    const first = flow.add(input)
    await expect(flow.add(input)).resolves.toBe(false)
    await expect(flow.submit('')).resolves.toBe(false)
    respond({ orderId: 1, items: [] })
    await first
    expect(calls.filter((c) => c.method === 'POST')).toHaveLength(1)
  })

  it.each([
    [session(), null],
    [session({ checkoutInProgress: true }), '結帳中不能點餐'],
    [session({ pendingRecheckout: true }), '此用餐紀錄待重新結帳，不能點餐'],
    [session({ status: 'CLOSED' }), '用餐紀錄不在使用中，不能點餐'],
  ])('不能點餐的原因', (value, reason) => {
    expect(orderBlockedReason(value)).toBe(reason)
  })
})
