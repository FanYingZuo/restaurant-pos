import { describe, expect, it, vi } from 'vitest'
import { parseEntry, takeEntry } from './entry'

const fakeWindow = (pathname: string, hash: string, search = '') => {
  const location = { pathname, search, hash }
  const history = {
    state: { position: 1 },
    replaceState: vi.fn((_state: unknown, _unused: string, url?: string) => {
      // 與瀏覽器相同：網址列換成新網址，片段跟著消失
      if (url !== undefined) Object.assign(location, { hash: new URL(url, 'http://x').hash })
    }),
  }
  return { location, history }
}

describe('顧客網址', () => {
  it('讀出用餐紀錄編號與網址片段的 token', () => {
    expect(parseEntry('/customer/order/12', '#t=test-token-xxxx')).toEqual({ sessionId: 12, token: 'test-token-xxxx' })
    expect(parseEntry('/customer/order/12/', '#t=test-token-xxxx')).toEqual({ sessionId: 12, token: 'test-token-xxxx' })
  })

  it.each([
    ['/customer/', '#t=test-token-xxxx', { sessionId: null, token: 'test-token-xxxx' }],
    ['/customer/order/abc', '', { sessionId: null, token: null }],
    ['/customer/order/12', '', { sessionId: 12, token: null }],
    ['/customer/order/12', '#x=1', { sessionId: 12, token: null }],
    ['/customer/order/12', '#t=', { sessionId: 12, token: null }],
  ])('%s %s', (pathname, hash, expected) => {
    expect(parseEntry(pathname, hash)).toEqual(expected)
  })

  it('讀出 token 後立刻清除網址列，保留路徑與查詢字串', () => {
    const win = fakeWindow('/customer/order/12', '#t=test-token-xxxx', '?lang=zh')
    expect(takeEntry(win)).toEqual({ sessionId: 12, token: 'test-token-xxxx' })
    expect(win.history.replaceState).toHaveBeenCalledWith({ position: 1 }, '', '/customer/order/12?lang=zh')
    expect(win.location.hash).toBe('')
  })

  it('網址沒有片段時不動網址列', () => {
    const win = fakeWindow('/customer/order/12', '')
    expect(takeEntry(win)).toEqual({ sessionId: 12, token: null })
    expect(win.history.replaceState).not.toHaveBeenCalled()
  })
})
