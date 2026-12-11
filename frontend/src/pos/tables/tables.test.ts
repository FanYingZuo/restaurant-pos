import { describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../shared/api/errors'
import type { TableView } from '../types'
import { boardSize, clampScale, fitScale, loadBoard, loadSubtotals, openTable, parseGuestCount, pinchScale } from './tables'

const table = (id: number, sessionId: number | null, extra: Partial<TableView> = {}): TableView =>
  ({
    id,
    tableNo: `A${id}`,
    capacity: 4,
    shape: 'SQUARE',
    width: 100,
    height: 100,
    x: 0,
    y: 0,
    area: '',
    inUse: sessionId !== null,
    session: sessionId === null ? null : { id: sessionId },
    ...extra,
  }) as TableView

describe('桌位看板', () => {
  it('載入版面與待重新結帳清單', async () => {
    const request = vi.fn(async (_m: string, path: string) =>
      path === '/api/pos/tables' ? [table(1, null)] : [{ id: 9 }],
    )
    await expect(loadBoard({ request } as never)).resolves.toEqual({
      tables: [table(1, null)],
      pending: [{ id: 9 }],
    })
    expect(request.mock.calls.map((c) => c[1])).toEqual([
      '/api/pos/tables',
      '/api/pos/sessions/pending-recheckout',
    ])
  })

  it('只替使用中的桌取小計；單桌失敗不影響其他桌', async () => {
    const request = vi.fn(async (_m: string, path: string) => {
      if (path.endsWith('/12')) throw new ApiError('network', null, null, 'trace-x')
      return { subtotal: 440 }
    })
    const subtotals = await loadSubtotals({ request } as never, [table(1, null), table(2, 11), table(3, 12)])
    expect(request.mock.calls.map((c) => c[1])).toEqual(['/api/pos/sessions/11', '/api/pos/sessions/12'])
    expect(subtotals).toEqual({ 11: 440 })
  })

  it('版面大小涵蓋所有桌位', () => {
    expect(boardSize([table(1, null, { x: 300, y: 20, width: 120 }), table(2, null, { x: 0, y: 500 })])).toEqual({
      width: 420,
      height: 600,
    })
    expect(boardSize([])).toEqual({ width: 0, height: 0 })
  })

  it('縮放限制在 0.3～3 倍，兩指距離決定比例', () => {
    expect([clampScale(0.1), clampScale(1.5), clampScale(9)]).toEqual([0.3, 1.5, 3])
    expect(pinchScale(1, 100, 200)).toBe(2)
    expect(pinchScale(2, 200, 100)).toBe(1)
    expect(pinchScale(1, 0, 100)).toBe(1)
  })

  it('初次顯示依寬度縮小，不放大', () => {
    expect(fitScale(500, 1000)).toBe(0.5)
    expect(fitScale(1000, 500)).toBe(1)
    expect(fitScale(1000, 0)).toBe(1)
  })
})

describe('開桌', () => {
  it.each([
    ['1', 1],
    [' 99 ', 99],
    ['0', null],
    ['100', null],
    ['2.5', null],
    ['-1', null],
    ['', null],
    ['兩位', null],
  ])('人數 "%s" → %s', (raw, expected) => {
    expect(parseGuestCount(raw)).toBe(expected)
  })

  it('成功回傳用餐紀錄編號', async () => {
    const request = vi.fn(async () => ({ id: 21 }))
    await expect(openTable({ request } as never, 3, 2)).resolves.toEqual({ ok: true, sessionId: 21 })
    expect(request).toHaveBeenCalledWith('POST', '/api/pos/tables/3/open', { body: { guestCount: 2 } })
  })

  it.each([
    ['TABLE_OCCUPIED', '此桌已被開啟', true],
    ['TABLE_NOT_FOUND', '找不到桌位', true],
    ['CONCURRENT_MODIFICATION', '資料已被更新，請重新操作', true],
    ['VALIDATION_ERROR', '輸入資料格式不正確', false],
  ])('%s 的提示與是否重新載入看板', async (code, message, reload) => {
    const request = vi.fn(async () => {
      throw new ApiError('server', code, 409, 'trace-open')
    })
    await expect(openTable({ request } as never, 3, 2)).resolves.toEqual({
      ok: false,
      failure: { message, requestId: 'trace-open' },
      reload,
    })
  })

  it('結果不明時重新載入看板，避免重複開桌', async () => {
    const request = vi.fn(async () => {
      throw new ApiError('network', null, null, 'trace-open')
    })
    await expect(openTable({ request } as never, 3, 2)).resolves.toMatchObject({ ok: false, reload: true })
  })
})
