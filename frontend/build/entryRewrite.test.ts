import { describe, expect, it } from 'vitest'
import { rewriteToEntry } from './entryRewrite'

describe('rewriteToEntry', () => {
  it.each(['/pos/', '/pos/pair'])('T1 %s → POS 入口', (url) => {
    expect(rewriteToEntry(url)).toBe('/pos/index.html')
  })

  it.each(['/kds/', '/kds/pair'])('T2 %s → 廚房入口', (url) => {
    expect(rewriteToEntry(url)).toBe('/kds/index.html')
  })

  it.each(['/customer/', '/customer/order/1'])('T3 %s → 顧客入口', (url) => {
    expect(rewriteToEntry(url)).toBe('/customer/index.html')
  })

  it('T4 沒有結尾斜線的 /pos → POS 入口', () => {
    expect(rewriteToEntry('/pos')).toBe('/pos/index.html')
  })

  it.each(['/posx', '/other', '/'])('T5 %s 不改寫', (url) => {
    expect(rewriteToEntry(url)).toBeNull()
  })

  it.each(['/api/pos/tables', '/ws'])('T6 %s 不改寫（交給代理）', (url) => {
    expect(rewriteToEntry(url)).toBeNull()
  })

  it.each(['/pos/src/main.ts', '/kds/favicon.ico', '/customer/assets/app.js?v=1', '/pos/index.html'])(
    'T7 靜態檔案 %s 不改寫',
    (url) => {
      expect(rewriteToEntry(url)).toBeNull()
    },
  )

  it('T8 判斷時忽略查詢字串，改寫後保留', () => {
    expect(rewriteToEntry('/customer/order/1?a=1')).toBe('/customer/index.html?a=1')
    expect(rewriteToEntry('/pos/pair?from=a.b')).toBe('/pos/index.html?from=a.b')
  })
})
