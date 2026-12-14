import { describe, expect, it, vi } from 'vitest'
import { ApiError } from '../shared/api/errors'
import { memoryStorage } from '../shared/device/testStorage'
import {
  createKdsBoardFlow,
  fromSnapshot,
  loadStation,
  removeItem,
  saveStation,
  timeText,
  upsertItem,
  type KdsItem,
} from './board'

const item = (orderItemId: number, over: Partial<KdsItem> = {}): KdsItem => ({
  orderItemId,
  orderId: 7,
  sessionId: 3,
  tableNo: 'A1',
  batchNo: 1,
  name: '牛肉麵',
  quantity: 1,
  note: '',
  modifiers: [],
  status: 'PENDING',
  version: 0,
  submittedAt: '2026-12-15T04:05:00Z',
  orderNote: '',
  ...over,
})

const ids = (state: { items: KdsItem[] }) => state.items.map((entry) => entry.orderItemId)

describe('清單狀態', () => {
  it('整份載入依品項編號遞增排列', () => {
    expect(ids(fromSnapshot([item(30), item(10), item(20)]))).toEqual([10, 20, 30])
  })

  it('版本大於或等於目前版本才更新；舊版本忽略', () => {
    const state = fromSnapshot([item(10, { version: 2 })])
    expect(upsertItem(state, item(10, { version: 1, status: 'IN_PROGRESS' }))).toBe(state)
    expect(upsertItem(state, item(10, { version: 2, quantity: 2 })).items[0].quantity).toBe(2)
    expect(upsertItem(state, item(10, { version: 3, status: 'IN_PROGRESS' })).items[0].status).toBe('IN_PROGRESS')
  })

  it('新品項依編號插入', () => {
    expect(ids(upsertItem(fromSnapshot([item(10), item(30)]), item(20)))).toEqual([10, 20, 30])
  })

  it('移除後，同一品項的更新在下次整份載入前都不再加回', () => {
    const state = removeItem(fromSnapshot([item(10, { version: 1 }), item(20)]), 10)
    expect(ids(state)).toEqual([20])
    expect(upsertItem(state, item(10, { version: 5 }))).toBe(state)
    expect(ids(fromSnapshot([item(10, { version: 6 })]))).toEqual([10])
  })

  it('移除清單上沒有的品項也記下，之後遲到的新增不會出現', () => {
    const state = removeItem(fromSnapshot([]), 10)
    expect(ids(upsertItem(state, item(10)))).toEqual([])
  })
})

describe('站別與時間', () => {
  it('記住選擇的站別；不合法的值視為未選', () => {
    const storage = memoryStorage()
    expect(loadStation(storage)).toBeNull()
    saveStation(storage, 'K2')
    expect(loadStation(storage)).toBe('K2')
    storage.setItem('restaurantpos.kds.station', 'K9')
    expect(loadStation(storage)).toBeNull()
  })

  it('送出時間以台北時間顯示時:分', () => {
    expect(timeText('2026-12-15T04:05:00Z')).toBe('12:05')
    expect(timeText('2026-12-15T16:30:00Z')).toBe('00:30')
  })
})

describe('廚房清單流程', () => {
  const board = { station: 'K1', generatedAt: '2026-12-15T04:06:00Z', items: [item(20, { version: 1 }), item(10)] }

  it('載入站別清單', async () => {
    const request = vi.fn(async () => board)
    const flow = createKdsBoardFlow({ request } as never, 'K1')
    await flow.load()
    expect(request).toHaveBeenCalledWith('GET', '/api/kds/stations/K1/items')
    expect(ids(flow.state.value.board)).toEqual([10, 20])
  })

  it('開始製作帶預期版本，成功後以回應的狀態與版本更新卡片', async () => {
    const request = vi.fn(async (method: string) =>
      method === 'GET' ? board : { orderItemId: 10, status: 'IN_PROGRESS', version: 1 },
    )
    const flow = createKdsBoardFlow({ request } as never, 'K1')
    await flow.load()
    await expect(flow.start(10)).resolves.toBe('done')
    expect(request).toHaveBeenLastCalledWith('POST', '/api/kds/stations/K1/items/10/start', {
      body: { expectedVersion: 0 },
    })
    expect(flow.state.value.board.items[0]).toMatchObject({ orderItemId: 10, status: 'IN_PROGRESS', version: 1 })
  })

  it('完成後從清單移除', async () => {
    const request = vi.fn(async (method: string) =>
      method === 'GET' ? board : { orderItemId: 20, status: 'DONE', version: 2 },
    )
    const flow = createKdsBoardFlow({ request } as never, 'K1')
    await flow.load()
    await expect(flow.complete(20)).resolves.toBe('done')
    expect(request).toHaveBeenLastCalledWith('POST', '/api/kds/stations/K1/items/20/complete', {
      body: { expectedVersion: 1 },
    })
    expect(ids(flow.state.value.board)).toEqual([10])
  })

  it('品項已被更新時顯示原因並整份重新載入', async () => {
    let calls = 0
    const request = vi.fn(async (method: string) => {
      if (method === 'GET') return calls++ === 0 ? board : { ...board, items: [item(10, { version: 4 })] }
      throw new ApiError('server', 'CONCURRENT_MODIFICATION', 409, 'trace-x')
    })
    const flow = createKdsBoardFlow({ request } as never, 'K1')
    await flow.load()
    await expect(flow.start(10)).resolves.toBe('failed')
    expect(flow.state.value.failure).toEqual({ message: '資料已被更新，請重新操作', requestId: 'trace-x' })
    expect(flow.state.value.board.items).toEqual([item(10, { version: 4 })])
  })

  it('品項已取消時立刻從清單移除並提示', async () => {
    let release: () => void = () => {}
    let calls = 0
    const request = vi.fn((method: string) => {
      if (method === 'GET') {
        if (calls++ === 0) return Promise.resolve(board)
        return new Promise((resolve) => {
          release = () => resolve({ ...board, items: [item(20, { version: 1 })] })
        })
      }
      return Promise.reject(new ApiError('server', 'ORDER_ITEM_CANCELLED', 409, 'trace-y'))
    })
    const flow = createKdsBoardFlow({ request } as never, 'K1')
    await flow.load()
    const outcome = flow.complete(10)
    await vi.waitFor(() => expect(request).toHaveBeenCalledTimes(3))
    expect(ids(flow.state.value.board)).toEqual([20])
    expect(flow.state.value.failure?.message).toBe('訂單品項已取消')
    release()
    await expect(outcome).resolves.toBe('failed')
  })

  it('同一品項處理中再按一次回 busy，不送請求；其他品項照常可按', async () => {
    let release: () => void = () => {}
    const request = vi.fn((method: string, path: string) => {
      if (method === 'GET') return Promise.resolve(board)
      if (path.includes('/10/'))
        return new Promise((resolve) => {
          release = () => resolve({ orderItemId: 10, status: 'IN_PROGRESS', version: 1 })
        })
      return Promise.resolve({ orderItemId: 20, status: 'DONE', version: 2 })
    })
    const flow = createKdsBoardFlow({ request } as never, 'K1')
    await flow.load()
    const first = flow.start(10)
    expect(flow.state.value.pending).toEqual([10])
    await expect(flow.complete(10)).resolves.toBe('busy')
    await expect(flow.complete(20)).resolves.toBe('done')
    release()
    await expect(first).resolves.toBe('done')
    expect(flow.state.value.pending).toEqual([])
  })

  it('不在清單上的品項回 failed，不送請求', async () => {
    const request = vi.fn(async () => board)
    const flow = createKdsBoardFlow({ request } as never, 'K1')
    await flow.load()
    await expect(flow.start(99)).resolves.toBe('failed')
    expect(request).toHaveBeenCalledTimes(1)
  })
})
