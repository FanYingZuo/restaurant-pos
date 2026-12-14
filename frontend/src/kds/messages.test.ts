import { describe, expect, it, vi } from 'vitest'
import { applyMessage, createKdsBoardFlow, fromSnapshot, parseMessage, type KdsItem } from './board'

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
const upsert = (entry: KdsItem) => ({ type: 'ITEM_UPSERT' as const, item: entry })
const remove = (orderItemId: number) => ({ type: 'ITEM_REMOVE' as const, orderItemId })

describe('推播訊息去重（品項編號＋版本）', () => {
  it('同一品項同一版本重送不改變結果', () => {
    const once = applyMessage(fromSnapshot([]), upsert(item(10, { version: 1 })))
    const twice = applyMessage(once, upsert(item(10, { version: 1 })))
    expect(twice.items).toEqual([item(10, { version: 1 })])
  })

  it('順序顛倒時，舊版本不覆蓋新版本', () => {
    const state = [upsert(item(10, { version: 2, status: 'IN_PROGRESS' })), upsert(item(10, { version: 1 }))].reduce(
      applyMessage,
      fromSnapshot([]),
    )
    expect(state.items).toEqual([item(10, { version: 2, status: 'IN_PROGRESS' })])
  })

  it('移除一律套用：不論清單上的版本多新', () => {
    const state = applyMessage(fromSnapshot([item(10, { version: 9 }), item(20)]), remove(10))
    expect(ids(state)).toEqual([20])
  })

  it('移除先到、新增後到（順序顛倒）時，品項不會出現', () => {
    const state = [remove(10), upsert(item(10))].reduce(applyMessage, fromSnapshot([]))
    expect(ids(state)).toEqual([])
  })

  it('移除重送不影響其他品項', () => {
    const state = [remove(10), remove(10)].reduce(applyMessage, fromSnapshot([item(10), item(20)]))
    expect(ids(state)).toEqual([20])
  })

  it('整板重新載入訊息不直接改清單（由流程重新載入）', () => {
    const state = fromSnapshot([item(10)])
    expect(applyMessage(state, { type: 'BOARD_RELOAD' })).toBe(state)
  })
})

describe('推播訊息格式', () => {
  it.each([
    [{ type: 'ITEM_REMOVE', orderItemId: 5 }, { type: 'ITEM_REMOVE', orderItemId: 5 }],
    [{ type: 'BOARD_RELOAD' }, { type: 'BOARD_RELOAD' }],
    [{ type: 'ITEM_UPSERT', item: item(5) }, { type: 'ITEM_UPSERT', item: item(5) }],
  ])('合格：%o', (raw, expected) => {
    expect(parseMessage(raw)).toEqual(expected)
  })

  it.each([
    null,
    'ITEM_REMOVE',
    { type: 'ITEM_REMOVE' },
    { type: 'ITEM_REMOVE', orderItemId: '5' },
    { type: 'ITEM_UPSERT' },
    { type: 'ITEM_UPSERT', item: { orderItemId: 5 } },
    { type: 'SOMETHING_ELSE' },
  ])('不合格：%o', (raw) => {
    expect(parseMessage(raw)).toBeNull()
  })
})

describe('清單流程收到推播', () => {
  const board = (items: KdsItem[]) => ({ station: 'K1', generatedAt: '2026-12-15T04:06:00Z', items })

  it('即時套用訊息', async () => {
    const request = vi.fn(async () => board([item(10)]))
    const flow = createKdsBoardFlow({ request } as never, 'K1')
    await flow.load()
    flow.receive(upsert(item(20)))
    flow.receive(remove(10))
    expect(ids(flow.state.value.board)).toEqual([20])
  })

  it('重新載入期間收到的訊息，在新清單上再套用一次', async () => {
    let release: () => void = () => {}
    const request = vi.fn(
      () =>
        new Promise((resolve) => {
          // 伺服器產生清單時還沒看到下面三則訊息的變化
          release = () => resolve(board([item(10), item(20, { version: 3 }), item(30)]))
        }),
    )
    const flow = createKdsBoardFlow({ request } as never, 'K1')
    const loading = flow.load()
    flow.receive(upsert(item(10, { version: 1, status: 'IN_PROGRESS' })))
    flow.receive(upsert(item(20, { version: 2 })))
    flow.receive(remove(30))
    release()
    await loading
    expect(flow.state.value.board.items).toEqual([
      item(10, { version: 1, status: 'IN_PROGRESS' }),
      item(20, { version: 3 }),
    ])
  })

  it('整板重新載入訊息觸發重新載入；載入中再要求只在結束後多載一次', async () => {
    const releases: (() => void)[] = []
    const request = vi.fn(
      () =>
        new Promise((resolve) => {
          releases.push(() => resolve(board([item(releases.length)])))
        }),
    )
    const flow = createKdsBoardFlow({ request } as never, 'K1')
    const first = flow.load()
    flow.receive({ type: 'BOARD_RELOAD' })
    flow.receive({ type: 'BOARD_RELOAD' })
    void flow.load()
    expect(request).toHaveBeenCalledTimes(1)
    releases[0]()
    await first
    await vi.waitFor(() => expect(request).toHaveBeenCalledTimes(2))
    releases[1]()
    await vi.waitFor(() => expect(flow.state.value.loading).toBe(false))
    expect(request).toHaveBeenCalledTimes(2)
  })

  it('換站別或離開頁面後停止的流程不再更新清單', async () => {
    let release: () => void = () => {}
    const request = vi.fn(
      () =>
        new Promise((resolve) => {
          release = () => resolve(board([item(10)]))
        }),
    )
    const flow = createKdsBoardFlow({ request } as never, 'K1')
    const loading = flow.load()
    flow.dispose()
    release()
    await loading
    flow.receive(upsert(item(20)))
    expect(flow.state.value.board.items).toEqual([])
  })
})
