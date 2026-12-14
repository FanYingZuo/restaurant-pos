import { describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../shared/api/errors'
import type { TableView } from '../types'
import {
  createLayoutFlow,
  moveTo,
  newTablePosition,
  parseTableForm,
  resizeTo,
  tableChanges,
  type TableFields,
} from './layout'

const table = (over: Partial<TableView> = {}): TableView => ({
  id: 1,
  tableNo: 'A1',
  capacity: 4,
  shape: 'RECTANGLE',
  width: 120,
  height: 80,
  x: 100,
  y: 100,
  area: '',
  inUse: false,
  session: null,
  ...over,
})

describe('拖曳與縮放', () => {
  it('移動時依畫面縮放換算、對齊 10 的格線', () => {
    expect(moveTo({ x: 100, y: 100 }, 47, -23, 1)).toEqual({ x: 150, y: 80 })
    expect(moveTo({ x: 100, y: 100 }, 47, 0, 0.5)).toEqual({ x: 190, y: 100 })
  })

  it('座標限制在 0～5000', () => {
    expect(moveTo({ x: 100, y: 100 }, -500, -500, 1)).toEqual({ x: 0, y: 0 })
    expect(moveTo({ x: 4900, y: 4900 }, 900, 900, 1)).toEqual({ x: 5000, y: 5000 })
  })

  it('長方形寬高各自縮放，限制在 40～400', () => {
    expect(resizeTo('RECTANGLE', { width: 120, height: 80 }, 33, 500, 1)).toEqual({ width: 150, height: 400 })
    expect(resizeTo('RECTANGLE', { width: 120, height: 80 }, -200, 0, 1)).toEqual({ width: 40, height: 80 })
  })

  it('方形與圓形縮放時高度等於寬度', () => {
    expect(resizeTo('SQUARE', { width: 80, height: 80 }, 26, -100, 1)).toEqual({ width: 110, height: 110 })
    expect(resizeTo('ROUND', { width: 80, height: 80 }, 13, 0, 0.5)).toEqual({ width: 110, height: 110 })
  })
})

describe('桌位表單', () => {
  const form = { tableNo: ' B2 ', capacity: '6', shape: 'RECTANGLE' as const, width: '160', height: '90', area: ' 窗邊 ' }

  it('長方形照輸入的寬高；桌號與區域去掉前後空白', () => {
    expect(parseTableForm(form)).toEqual({
      ok: true,
      value: { tableNo: 'B2', capacity: 6, shape: 'RECTANGLE', width: 160, height: 90, area: '窗邊' },
    })
  })

  it('方形與圓形的高度一律等於寬度', () => {
    expect(parseTableForm({ ...form, shape: 'ROUND', height: '' })).toMatchObject({
      ok: true,
      value: { width: 160, height: 160 },
    })
  })

  it.each([
    [{ tableNo: '  ' }, '桌號要 1～20 字'],
    [{ tableNo: '一'.repeat(21) }, '桌號要 1～20 字'],
    [{ capacity: '0' }, '人數要 1～50 的整數'],
    [{ capacity: '2.5' }, '人數要 1～50 的整數'],
    [{ width: '39' }, '大小要 40～400 的整數'],
    [{ height: '401' }, '大小要 40～400 的整數'],
    [{ area: '一'.repeat(33) }, '區域最多 32 字'],
  ])('不合格的輸入 %o：%s', (change, message) => {
    expect(parseTableForm({ ...form, ...change })).toEqual({ ok: false, message })
  })

  it('只送有變的欄位；沒變回 null', () => {
    const original = table()
    expect(tableChanges(original, { x: 100, y: 100 })).toBeNull()
    expect(tableChanges(original, { x: 150, y: 100 })).toEqual({ x: 150 })
    expect(
      tableChanges(original, { tableNo: 'A1', capacity: 6, shape: 'SQUARE', width: 120, height: 120, area: '' }),
    ).toEqual({ capacity: 6, shape: 'SQUARE', height: 120 })
  })

  it('新桌放在所有桌位下方、靠左', () => {
    expect(newTablePosition([])).toEqual({ x: 20, y: 20 })
    expect(newTablePosition([table({ y: 100, height: 80 }), table({ y: 300, height: 45 })])).toEqual({ x: 20, y: 370 })
    expect(newTablePosition([table({ y: 4990, height: 80 })])).toEqual({ x: 20, y: 5000 })
  })
})

describe('桌位版面流程', () => {
  const fields: TableFields = {
    tableNo: 'B2',
    capacity: 6,
    shape: 'RECTANGLE',
    width: 160,
    height: 90,
    x: 20,
    y: 20,
    area: '',
  }

  it('新增、修改、刪除成功後都重新載入桌位', async () => {
    const request = vi.fn(async (method: string, _path: string, _options?: unknown) =>
      method === 'GET' ? [table()] : method === 'DELETE' ? undefined : table(),
    )
    const flow = createLayoutFlow({ request } as never)
    await flow.load()
    await expect(flow.create(fields)).resolves.toBe('done')
    await expect(flow.update(1, { x: 150 })).resolves.toBe('done')
    await expect(flow.remove(1)).resolves.toBe('done')
    expect(request.mock.calls).toEqual([
      ['GET', '/api/pos/tables'],
      ['POST', '/api/pos/tables', { body: fields }],
      ['GET', '/api/pos/tables'],
      ['PATCH', '/api/pos/tables/1', { body: { x: 150 } }],
      ['GET', '/api/pos/tables'],
      ['DELETE', '/api/pos/tables/1'],
      ['GET', '/api/pos/tables'],
    ])
    expect(flow.state.value.tables).toEqual([table()])
  })

  it.each([
    ['TABLE_OCCUPIED', '桌位使用中'],
    ['TABLE_NO_DUPLICATE', '桌號重複'],
  ])('被拒（%s）時顯示原因，並重新載入還原畫面上的位置', async (code, message) => {
    const request = vi.fn(async (method: string) => {
      if (method === 'GET') return [table()]
      throw new ApiError('server', code, 409, 'trace-x')
    })
    const flow = createLayoutFlow({ request } as never)
    await expect(flow.update(1, { x: 150 })).resolves.toBe('failed')
    expect(flow.state.value.failure?.message).toBe(message)
    expect(request.mock.calls.at(-1)).toEqual(['GET', '/api/pos/tables'])
    expect(flow.state.value.tables).toEqual([table()])
  })

  it('操作進行中再按一次回 busy', async () => {
    let release: () => void = () => {}
    const request = vi.fn((method: string) =>
      method === 'GET'
        ? Promise.resolve([])
        : new Promise<void>((resolve) => {
            release = resolve
          }),
    )
    const flow = createLayoutFlow({ request } as never)
    const first = flow.remove(1)
    await expect(flow.update(1, { x: 10 })).resolves.toBe('busy')
    release()
    await expect(first).resolves.toBe('done')
  })
})
