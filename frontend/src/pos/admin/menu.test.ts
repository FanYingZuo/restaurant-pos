import { describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../shared/api/errors'
import {
  changedFields,
  createMenuAdminFlow,
  imageProblem,
  moveId,
  parseLimits,
  parseMoney,
  parseText,
  unsellableReasons,
  type AdminCategory,
  type AdminItem,
} from './menu'

const item = (over: Partial<AdminItem> = {}): AdminItem => ({
  id: 11,
  categoryId: 1,
  name: '牛肉麵',
  price: 180,
  station: 'K1',
  active: true,
  soldOutBusinessDate: null,
  soldOut: false,
  sellable: true,
  imageKey: null,
  displayOrder: 0,
  modifierGroups: [],
  ...over,
})

const category = (over: Partial<AdminCategory> = {}): AdminCategory => ({
  id: 1,
  name: '麵類',
  displayOrder: 0,
  active: true,
  items: [item()],
  ...over,
})

describe('輸入檢查', () => {
  it('名稱去掉前後空白後 1～上限字', () => {
    expect(parseText(' 飯類 ', 50)).toBe('飯類')
    expect(parseText('   ', 50)).toBeNull()
    expect(parseText('一'.repeat(50), 50)).toBe('一'.repeat(50))
    expect(parseText('一'.repeat(51), 50)).toBeNull()
  })

  it.each([
    ['0', 0],
    [' 180 ', 180],
    ['9999999', 9999999],
    ['10000000', null],
    ['1.5', null],
    ['-1', null],
    ['', null],
    ['１２', null],
  ])('金額 %j → %j', (raw, expected) => {
    expect(parseMoney(raw)).toBe(expected)
  })

  it('選項群組的最少與最多', () => {
    expect(parseLimits('0', '2')).toEqual({ ok: true, value: { minSelect: 0, maxSelect: 2 } })
    expect(parseLimits(' 1 ', '1')).toEqual({ ok: true, value: { minSelect: 1, maxSelect: 1 } })
    expect(parseLimits('21', '21')).toEqual({ ok: false, message: '最少要 0～20 的整數' })
    expect(parseLimits('0', '0')).toEqual({ ok: false, message: '最多要 1～20 的整數' })
    expect(parseLimits('3', '2')).toEqual({ ok: false, message: '最少不能大於最多' })
  })

  it('圖片先在平板檢查大小與格式；格式不明交給伺服器判斷', () => {
    const MB = 1024 * 1024
    expect(imageProblem({ size: 2 * MB, type: 'image/png' })).toBeNull()
    expect(imageProblem({ size: 2 * MB + 1, type: 'image/jpeg' })).toBe('圖片要 2 MB 以下')
    expect(imageProblem({ size: 100, type: 'image/gif' })).toBe('只接受 JPEG 或 PNG 圖片')
    expect(imageProblem({ size: 100, type: '' })).toBeNull()
    expect(imageProblem({ size: 0, type: 'image/png' })).toBe('檔案是空的')
  })

  it('只回有變的欄位；沒變回 null', () => {
    const original = { name: '牛肉麵', price: 180, station: 'K1' }
    expect(changedFields(original, { name: '牛肉麵', price: 180 })).toBeNull()
    expect(changedFields(original, { name: '紅燒牛肉麵', price: 180, station: 'K2' })).toEqual({
      name: '紅燒牛肉麵',
      station: 'K2',
    })
  })
})

describe('排序', () => {
  it('上移、下移；到頂或到底回 null', () => {
    expect(moveId([1, 2, 3], 2, -1)).toEqual([2, 1, 3])
    expect(moveId([1, 2, 3], 2, 1)).toEqual([1, 3, 2])
    expect(moveId([1, 2, 3], 1, -1)).toBeNull()
    expect(moveId([1, 2, 3], 3, 1)).toBeNull()
    expect(moveId([1, 2, 3], 9, 1)).toBeNull()
  })
})

describe('不可點的原因', () => {
  it('可販售時沒有原因', () => {
    expect(unsellableReasons(category(), item())).toEqual([])
  })

  it('列出下架、今日售完、分類下架、選項不足', () => {
    const group = { id: 5, name: '辣度', minSelect: 1, maxSelect: 1, allowDuplicate: false, displayOrder: 0, modifiers: [] }
    expect(
      unsellableReasons(
        category({ active: false }),
        item({ active: false, soldOut: true, sellable: false, modifierGroups: [group] }),
      ),
    ).toEqual(['下架', '今日售完', '分類下架', '「辣度」的選項少於最少可選'])
  })
})

describe('菜單管理流程', () => {
  const tree = { categories: [category()] }

  const setup = () => {
    const request = vi.fn(async (method: string, _path: string, _options?: unknown) => (method === 'GET' ? tree : undefined))
    return { request, flow: createMenuAdminFlow({ request } as never) }
  }

  it('載入菜單樹', async () => {
    const { request, flow } = setup()
    await flow.load()
    expect(request).toHaveBeenCalledWith('GET', '/api/pos/menu')
    expect(flow.state.value.categories).toEqual(tree.categories)
  })

  type Flow = ReturnType<typeof createMenuAdminFlow>
  it.each<[string, (flow: Flow) => Promise<unknown>, string, string, unknown]>([
    ['新增分類', (f) => f.createCategory('飯類', true), 'POST', '/api/pos/menu/categories', { name: '飯類', active: true }],
    ['修改分類', (f) => f.updateCategory(1, { active: false }), 'PATCH', '/api/pos/menu/categories/1', { active: false }],
    ['刪除分類', (f) => f.deleteCategory(1), 'DELETE', '/api/pos/menu/categories/1', undefined],
    ['分類排序', (f) => f.reorderCategories([2, 1]), 'PUT', '/api/pos/menu/categories/order', { ids: [2, 1] }],
    [
      '新增品項',
      (f) => f.createItem({ categoryId: 1, name: '滷肉飯', price: 50, station: 'K2', active: false }),
      'POST',
      '/api/pos/menu/items',
      { categoryId: 1, name: '滷肉飯', price: 50, station: 'K2', active: false },
    ],
    ['修改品項', (f) => f.updateItem(11, { price: 200 }), 'PATCH', '/api/pos/menu/items/11', { price: 200 }],
    ['刪除品項', (f) => f.deleteItem(11), 'DELETE', '/api/pos/menu/items/11', undefined],
    ['品項排序', (f) => f.reorderItems(1, [12, 11]), 'PUT', '/api/pos/menu/categories/1/items/order', { ids: [12, 11] }],
    ['設為售完', (f) => f.setSoldOut(11, true), 'POST', '/api/pos/menu/items/11/sold-out', undefined],
    ['恢復供應', (f) => f.setSoldOut(11, false), 'DELETE', '/api/pos/menu/items/11/sold-out', undefined],
    [
      '新增選項群組',
      (f) => f.createGroup(11, { name: '辣度', minSelect: 1, maxSelect: 1, allowDuplicate: false }),
      'POST',
      '/api/pos/menu/items/11/modifier-groups',
      { name: '辣度', minSelect: 1, maxSelect: 1, allowDuplicate: false },
    ],
    ['修改選項群組', (f) => f.updateGroup(5, { maxSelect: 2 }), 'PATCH', '/api/pos/menu/modifier-groups/5', { maxSelect: 2 }],
    ['刪除選項群組', (f) => f.deleteGroup(5), 'DELETE', '/api/pos/menu/modifier-groups/5', undefined],
    [
      '選項群組排序',
      (f) => f.reorderGroups(11, [6, 5]),
      'PUT',
      '/api/pos/menu/items/11/modifier-groups/order',
      { ids: [6, 5] },
    ],
    [
      '新增選項',
      (f) => f.createModifier(5, { name: '小辣', priceDelta: 0 }),
      'POST',
      '/api/pos/menu/modifier-groups/5/modifiers',
      { name: '小辣', priceDelta: 0 },
    ],
    ['修改選項', (f) => f.updateModifier(7, { priceDelta: 10 }), 'PATCH', '/api/pos/menu/modifiers/7', { priceDelta: 10 }],
    ['刪除選項', (f) => f.deleteModifier(7), 'DELETE', '/api/pos/menu/modifiers/7', undefined],
    [
      '選項排序',
      (f) => f.reorderModifiers(5, [8, 7]),
      'PUT',
      '/api/pos/menu/modifier-groups/5/modifiers/order',
      { ids: [8, 7] },
    ],
    ['刪除圖片', (f) => f.deleteImage(11), 'DELETE', '/api/pos/menu/items/11/image', undefined],
  ])('%s：送出後重新載入菜單', async (_name, call, method, path, body) => {
    const { request, flow } = setup()
    await expect(call(flow)).resolves.toBe('done')
    expect(request.mock.calls).toEqual([
      body === undefined ? [method, path] : [method, path, { body }],
      ['GET', '/api/pos/menu'],
    ])
  })

  it('上傳圖片以 multipart 欄位 file 送出', async () => {
    const { request, flow } = setup()
    const file = new Blob([new Uint8Array([0xff, 0xd8, 0xff])], { type: 'image/jpeg' })
    await expect(flow.uploadImage(11, file)).resolves.toBe('done')
    const [method, path, options] = request.mock.calls[0]
    expect([method, path]).toEqual(['PUT', '/api/pos/menu/items/11/image'])
    const body = (options as { body: FormData }).body
    expect(body).toBeInstanceOf(FormData)
    expect((body.get('file') as Blob).size).toBe(3)
  })

  it.each([
    ['MENU_ITEM_NOT_ARCHIVED', '品項必須先下架才可刪除'],
    ['MENU_CATEGORY_IN_USE', '分類仍有品項，無法執行此操作'],
    ['INVALID_SORT_REQUEST', '排序內容不合法'],
  ])('被拒（%s）時顯示原因並重新載入', async (code, message) => {
    const request = vi.fn(async (method: string) => {
      if (method === 'GET') return tree
      throw new ApiError('server', code, 409, 'trace-x')
    })
    const flow = createMenuAdminFlow({ request } as never)
    await expect(flow.deleteItem(11)).resolves.toBe('failed')
    expect(flow.state.value.failure).toEqual({ message, requestId: 'trace-x' })
    expect(request.mock.calls.at(-1)).toEqual(['GET', '/api/pos/menu'])
  })

  it('操作進行中再按一次回 busy，不送請求', async () => {
    let release: () => void = () => {}
    const request = vi.fn((method: string) =>
      method === 'GET'
        ? Promise.resolve(tree)
        : new Promise<void>((resolve) => {
            release = resolve
          }),
    )
    const flow = createMenuAdminFlow({ request } as never)
    const first = flow.setSoldOut(11, true)
    await expect(flow.setSoldOut(11, true)).resolves.toBe('busy')
    expect(request).toHaveBeenCalledTimes(1)
    release()
    await expect(first).resolves.toBe('done')
  })
})
