import { describe, expect, it, vi } from 'vitest'
import { ApiError } from '../shared/api/errors'
import { createSessionFlow, customerFailure, sessionNotice, type CustomerSession } from './session'

const session = (over: Partial<CustomerSession> = {}): CustomerSession => ({
  sessionId: 12,
  status: 'OPEN',
  tableNo: 'A1',
  qrExpiresAt: '2026-12-15T08:00:00Z',
  expired: false,
  canOrder: true,
  serviceChargeEnabled: true,
  ...over,
})

describe('用餐狀態提示', () => {
  it.each<[Partial<CustomerSession>, string | null]>([
    [{}, null],
    [{ status: 'CLOSED', expired: true, canOrder: false }, '用餐已結束，仍可查看本桌訂單'],
    [{ status: 'CANCELLED', canOrder: false }, '本桌用餐已取消，請洽服務人員'],
    [{ expired: true, canOrder: false }, 'QR 已過期：可查看本桌訂單，但不能再點餐；需要加點請洽服務人員'],
    [{ canOrder: false }, '本桌正在結帳或暫停點餐，目前無法點餐，請洽服務人員'],
  ])('%o → %s', (over, expected) => {
    expect(sessionNotice(session(over))).toBe(expected)
  })
})

describe('顧客錯誤提示', () => {
  it.each([
    ['SESSION_TOKEN_INVALID', '連結無效，請洽服務人員'],
    ['QR_EXPIRED', 'QR 已過期，請洽服務人員'],
    ['CHECKOUT_IN_PROGRESS', '正在結帳，無法再點餐'],
    ['SESSION_NOT_OPEN', '用餐已結束'],
    ['SESSION_PENDING_RECHECKOUT', '本桌目前無法點餐，請洽服務人員'],
    ['CUSTOMER_ORDER_TOO_FAST', '送單太頻繁，請稍候再試'],
    ['CUSTOMER_ORDER_LIMIT', '已達單次或本桌訂單數量上限，請洽服務人員'],
    ['MENU_ITEM_NOT_SELLABLE', '部分品項已售完，請調整後再送'],
  ])('%s → %s', (code, message) => {
    expect(customerFailure(new ApiError('server', code, 409, 'trace-x'))).toEqual({ message, requestId: 'trace-x' })
  })

  it('其他錯誤沿用共用訊息', () => {
    expect(customerFailure(new ApiError('server', 'INVALID_QUANTITY', 400, 'trace-y')).message).toBe('數量不合法')
  })
})

describe('驗證用餐紀錄', () => {
  it('以用餐紀錄編號查詢目前狀態', async () => {
    const request = vi.fn(async () => session())
    const flow = createSessionFlow({ request } as never, 12)
    await flow.verify()
    expect(request).toHaveBeenCalledWith('GET', '/api/customer/sessions/12')
    expect(flow.state.value.session).toEqual(session())
    expect(flow.state.value.invalid).toBe(false)
  })

  it('連結無效時標示無效，不再顯示舊狀態', async () => {
    let fail = false
    const request = vi.fn(async () => {
      if (fail) throw new ApiError('server', 'SESSION_TOKEN_INVALID', 401, 'trace-z')
      return session()
    })
    const flow = createSessionFlow({ request } as never, 12)
    await flow.verify()
    fail = true
    await flow.verify()
    expect(flow.state.value).toMatchObject({
      session: null,
      invalid: true,
      failure: { message: '連結無效，請洽服務人員', requestId: 'trace-z' },
    })
  })

  it('網路錯誤時保留上次的狀態並顯示原因', async () => {
    let fail = false
    const request = vi.fn(async () => {
      if (fail) throw new ApiError('network', null, null, '')
      return session()
    })
    const flow = createSessionFlow({ request } as never, 12)
    await flow.verify()
    fail = true
    await flow.verify()
    expect(flow.state.value.session).toEqual(session())
    expect(flow.state.value.invalid).toBe(false)
    expect(flow.state.value.failure).not.toBeNull()
  })
})
