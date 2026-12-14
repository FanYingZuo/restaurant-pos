import { describe, expect, it, vi } from 'vitest'
import { ApiError } from '../shared/api/errors'
import { createSubmitFlow, followUpFor, resultText, type CustomerSubmitResult } from './submit'

const items = [{ menuItemId: 12, quantity: 2, modifiers: [{ modifierId: 5, quantity: 1 }], note: '少辣' }]
const created: CustomerSubmitResult = { batchNo: 3, itemCount: 1, replayed: false }
const rejected = (code: string, status = 409) => new ApiError('server', code, status, 'trace-x')

type Body = { requestId: string; items: unknown; note: string }
const bodyOf = (request: ReturnType<typeof vi.fn>, call: number) =>
  (request.mock.calls[call] as unknown as [string, string, { body: Body }])[2].body

describe('顧客送單', () => {
  it('送出購物車內容與請求編號；訂單備註去頭尾空白', async () => {
    const request = vi.fn(async () => created)
    const flow = createSubmitFlow({ request } as never, 12)
    expect(await flow.submit(items, '  不要香菜 ')).toEqual(created)
    expect(request).toHaveBeenCalledWith('POST', '/api/customer/sessions/12/orders', {
      body: { requestId: expect.stringMatching(/^[A-Za-z0-9_-]{1,64}$/), items, note: '不要香菜' },
    })
    expect(flow.state.value).toMatchObject({ busy: false, pending: null, failure: null, result: created })
  })

  it('結果不明時鎖住內容，只能用同一個請求編號與同樣內容重送', async () => {
    let fail = true
    const request = vi.fn(async () => {
      if (fail) throw new ApiError('network', null, null, '')
      return { ...created, replayed: true }
    })
    const flow = createSubmitFlow({ request } as never, 12)
    expect(await flow.submit(items, '不要香菜')).toBeNull()
    expect(flow.state.value.pending).toEqual({ items, note: '不要香菜' })
    expect(flow.state.value.failure?.message).toContain('重新送出')

    expect(await flow.submit([], '別的內容')).toBeNull()
    expect(request).toHaveBeenCalledTimes(1)

    fail = false
    expect(await flow.retry()).toEqual({ ...created, replayed: true })
    expect(bodyOf(request, 1)).toEqual(bodyOf(request, 0))
    expect(flow.state.value.pending).toBeNull()
  })

  it('伺服器明確拒絕時不鎖內容，下一次用新的請求編號', async () => {
    let fail = true
    const request = vi.fn(async () => {
      if (fail) throw rejected('CHECKOUT_IN_PROGRESS')
      return created
    })
    const flow = createSubmitFlow({ request } as never, 12)
    expect(await flow.submit(items, '')).toBeNull()
    expect(flow.state.value.pending).toBeNull()
    expect(flow.state.value.failure).toEqual({ message: '正在結帳，無法再點餐', requestId: 'trace-x' })
    fail = false
    await flow.submit(items, '')
    expect(bodyOf(request, 1).requestId).not.toBe(bodyOf(request, 0).requestId)
  })

  it('請求編號重複但內容不同時提示再送一次，並換新的請求編號', async () => {
    let fail = true
    const request = vi.fn(async () => {
      if (fail) throw rejected('DUPLICATE_REQUEST')
      return created
    })
    const flow = createSubmitFlow({ request } as never, 12)
    await flow.submit(items, '')
    expect(flow.state.value.failure?.message).toBe('這次送單與先前的請求衝突，請再按一次「送出訂單」')
    fail = false
    await flow.submit(items, '')
    expect(bodyOf(request, 1).requestId).not.toBe(bodyOf(request, 0).requestId)
  })

  it('送出中再按不會重複送', async () => {
    let finish: (value: CustomerSubmitResult) => void = () => {}
    const request = vi.fn(() => new Promise<CustomerSubmitResult>((resolve) => (finish = resolve)))
    const flow = createSubmitFlow({ request } as never, 12)
    const first = flow.submit(items, '')
    expect(flow.state.value.busy).toBe(true)
    expect(await flow.submit(items, '')).toBeNull()
    finish(created)
    expect(await first).toEqual(created)
    expect(request).toHaveBeenCalledTimes(1)
  })

  it.each([
    ['SESSION_TOKEN_INVALID', 'invalid'],
    ['QR_EXPIRED', 'session'],
    ['CHECKOUT_IN_PROGRESS', 'session'],
    ['SESSION_NOT_OPEN', 'session'],
    ['SESSION_PENDING_RECHECKOUT', 'session'],
    ['MENU_ITEM_NOT_SELLABLE', 'menu'],
    ['MENU_ITEM_NOT_FOUND', 'menu'],
    ['INVALID_MODIFIER_SELECTION', 'menu'],
    ['MODIFIER_GROUP_SELECTION_OUT_OF_RANGE', 'menu'],
    ['MODIFIER_DUPLICATE_NOT_ALLOWED', 'menu'],
    ['CUSTOMER_ORDER_TOO_FAST', 'none'],
    ['CUSTOMER_ORDER_LIMIT', 'none'],
  ])('%s 之後要做：%s', (code, expected) => {
    expect(followUpFor(rejected(code))).toBe(expected)
  })

  it('網路錯誤不需要另外處理（等重送）', () => {
    expect(followUpFor(new ApiError('network', null, null, ''))).toBe('none')
  })

  it('送出結果的說明', () => {
    expect(resultText(created)).toBe('已送出第 3 批，共 1 項')
    expect(resultText({ ...created, replayed: true })).toBe('已確認送出第 3 批，共 1 項（先前那次已送達，沒有重複出單）')
  })
})
