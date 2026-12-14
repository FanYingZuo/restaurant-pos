import { shallowRef } from 'vue'
import type { ApiClient } from '../shared/api/client'
import { ApiError } from '../shared/api/errors'
import type { KeyValueStorage } from '../shared/device/deviceStore'
import { toFailure, type Failure } from '../shared/ui/failure'

export type Station = 'K1' | 'K2'
export const STATIONS: Station[] = ['K1', 'K2']

export interface KdsModifier {
  name: string
  quantity: number
}

/** API 合約 KdsItem。 */
export interface KdsItem {
  orderItemId: number
  orderId: number
  sessionId: number
  tableNo: string
  batchNo: number
  name: string
  quantity: number
  note: string
  modifiers: KdsModifier[]
  status: 'PENDING' | 'IN_PROGRESS'
  version: number
  submittedAt: string
  orderNote: string
}

interface KdsBoardResponse {
  station: Station
  generatedAt: string
  items: KdsItem[]
}

interface KdsTransitionResult {
  orderItemId: number
  status: string
  version: number
}

export const STATUS_LABELS: Record<KdsItem['status'], string> = { PENDING: '待處理', IN_PROGRESS: '製作中' }

/**
 * 畫面上的清單。`removed` 記下已移除的品項：移除一律套用且視為最終狀態，
 * 遲到或重送的舊更新不會把品項加回來；下次整份載入時清空。
 */
export interface BoardState {
  items: KdsItem[]
  removed: number[]
}

export const emptyBoard = (): BoardState => ({ items: [], removed: [] })

const byId = (a: KdsItem, b: KdsItem) => a.orderItemId - b.orderItemId

export function fromSnapshot(items: KdsItem[]): BoardState {
  return { items: [...items].sort(byId), removed: [] }
}

/** 品項新增或更新：版本 ≥ 目前版本才套用；已移除的品項不加回。沒有變化時回傳原物件。 */
export function upsertItem(state: BoardState, item: KdsItem): BoardState {
  if (state.removed.includes(item.orderItemId)) return state
  const current = state.items.find((entry) => entry.orderItemId === item.orderItemId)
  if (current && item.version < current.version) return state
  const items = current
    ? state.items.map((entry) => (entry.orderItemId === item.orderItemId ? item : entry))
    : [...state.items, item].sort(byId)
  return { ...state, items }
}

/** 品項移除：一律套用。 */
export function removeItem(state: BoardState, orderItemId: number): BoardState {
  return {
    items: state.items.filter((entry) => entry.orderItemId !== orderItemId),
    removed: state.removed.includes(orderItemId) ? state.removed : [...state.removed, orderItemId],
  }
}

/** 推播訊息（API 合約 KdsMessage）。 */
export type KdsMessage =
  | { type: 'ITEM_UPSERT'; item: KdsItem }
  | { type: 'ITEM_REMOVE'; orderItemId: number }
  | { type: 'BOARD_RELOAD' }

/** 可靠性契約：以品項編號＋版本去重，只套用版本 ≥ 目前版本的更新；移除一律套用。整板重新載入由流程處理。 */
export function applyMessage(state: BoardState, message: KdsMessage): BoardState {
  if (message.type === 'ITEM_UPSERT') return upsertItem(state, message.item)
  if (message.type === 'ITEM_REMOVE') return removeItem(state, message.orderItemId)
  return state
}

const isRecord = (value: unknown): value is Record<string, unknown> => typeof value === 'object' && value !== null

function isKdsItem(value: unknown): value is KdsItem {
  return (
    isRecord(value) &&
    typeof value.orderItemId === 'number' &&
    typeof value.version === 'number' &&
    (value.status === 'PENDING' || value.status === 'IN_PROGRESS') &&
    typeof value.name === 'string' &&
    typeof value.tableNo === 'string' &&
    Array.isArray(value.modifiers)
  )
}

/** 檢查推播內容；格式不對回 null（忽略，定時對帳會補正）。 */
export function parseMessage(raw: unknown): KdsMessage | null {
  if (!isRecord(raw)) return null
  switch (raw.type) {
    case 'ITEM_UPSERT':
      return isKdsItem(raw.item) ? { type: 'ITEM_UPSERT', item: raw.item } : null
    case 'ITEM_REMOVE':
      return typeof raw.orderItemId === 'number' ? { type: 'ITEM_REMOVE', orderItemId: raw.orderItemId } : null
    case 'BOARD_RELOAD':
      return { type: 'BOARD_RELOAD' }
    default:
      return null
  }
}

const STATION_KEY = 'restaurantpos.kds.station'

/** 平板記住的站別；沒選過或值不合法回 null。 */
export function loadStation(storage: KeyValueStorage): Station | null {
  try {
    const value = storage.getItem(STATION_KEY)
    return STATIONS.find((station) => station === value) ?? null
  } catch {
    return null
  }
}

export function saveStation(storage: KeyValueStorage, station: Station): void {
  try {
    storage.setItem(STATION_KEY, station)
  } catch {
    // 儲存空間無法使用時只是下次要重選
  }
}

const timeFormat = new Intl.DateTimeFormat('en-GB', {
  timeZone: 'Asia/Taipei',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
})

/** 送出時間（台北時間 時:分）。 */
export const timeText = (iso: string) => timeFormat.format(new Date(iso))

export type KdsOutcome = 'done' | 'failed' | 'busy'

interface KdsBoardFlowState {
  loading: boolean
  /** 至少成功載入過一次。 */
  loaded: boolean
  board: BoardState
  /** 正在送出開始製作／完成的品項編號。 */
  pending: number[]
  /** 開始製作／完成失敗的原因。 */
  failure: Failure | null
  /** 載入清單失敗的原因；畫面保留上次的清單。 */
  loadFailure: Failure | null
}

/** 廚房清單（K1 畫面）：載入、開始製作、完成。 */
export function createKdsBoardFlow(client: Pick<ApiClient, 'request'>, station: Station) {
  const state = shallowRef<KdsBoardFlowState>({
    loading: false,
    loaded: false,
    board: emptyBoard(),
    pending: [],
    failure: null,
    loadFailure: null,
  })
  const update = (change: Partial<KdsBoardFlowState>) => (state.value = { ...state.value, ...change })
  const base = `/api/kds/stations/${station}/items`

  /** 整份載入中收到的訊息（含本機的開始製作／完成結果）；載入完成後在新清單上重放。 */
  let buffer: KdsMessage[] | null = null
  let inFlight: Promise<void> | null = null
  let again = false
  let disposed = false

  /** 套用一則訊息；整份載入中同時記下，等新清單到了再套用一次。 */
  function apply(message: KdsMessage): void {
    if (disposed) return
    buffer?.push(message)
    update({ board: applyMessage(state.value.board, message) })
  }

  /** 整份重新載入；載入中再要求時，只在這次結束後再載一次。 */
  function load(): Promise<void> {
    if (disposed) return Promise.resolve()
    if (inFlight) {
      again = true
      return inFlight
    }
    buffer = []
    update({ loading: true })
    inFlight = (async () => {
      try {
        const result = await client.request<KdsBoardResponse>('GET', base)
        if (!disposed) {
          const replay = buffer ?? []
          update({ board: replay.reduce(applyMessage, fromSnapshot(result.items)), loaded: true, loadFailure: null })
        }
      } catch (error) {
        if (!disposed) update({ loadFailure: toFailure(error) })
      } finally {
        buffer = null
        inFlight = null
        if (!disposed) update({ loading: false })
        if (again && !disposed) {
          again = false
          void load()
        }
      }
    })()
    return inFlight
  }

  async function transition(kind: 'start' | 'complete', orderItemId: number): Promise<KdsOutcome> {
    if (state.value.pending.includes(orderItemId)) return 'busy'
    const current = state.value.board.items.find((entry) => entry.orderItemId === orderItemId)
    if (!current) return 'failed'
    update({ pending: [...state.value.pending, orderItemId], failure: null })
    try {
      const result = await client.request<KdsTransitionResult>('POST', `${base}/${orderItemId}/${kind}`, {
        body: { expectedVersion: current.version },
      })
      const latest = state.value.board.items.find((entry) => entry.orderItemId === orderItemId) ?? current
      apply(
        result.status === 'PENDING' || result.status === 'IN_PROGRESS'
          ? { type: 'ITEM_UPSERT', item: { ...latest, status: result.status, version: result.version } }
          : { type: 'ITEM_REMOVE', orderItemId },
      )
      return 'done'
    } catch (error) {
      update({ failure: toFailure(error) })
      // 已取消或找不到：先從清單拿掉；其他原因都以伺服器的清單為準重新載入
      if (error instanceof ApiError && (error.code === 'ORDER_ITEM_CANCELLED' || error.code === 'KDS_ITEM_NOT_FOUND')) {
        apply({ type: 'ITEM_REMOVE', orderItemId })
      }
      await load()
      return 'failed'
    } finally {
      update({ pending: state.value.pending.filter((id) => id !== orderItemId) })
    }
  }

  return {
    state,
    station,
    load,
    start: (orderItemId: number) => transition('start', orderItemId),
    complete: (orderItemId: number) => transition('complete', orderItemId),
    clearFailure: () => update({ failure: null }),

    /** 推播訊息（K2）：整板重新載入就整份載入，其他依去重規則套用。 */
    receive(message: KdsMessage): void {
      if (message.type === 'BOARD_RELOAD') void load()
      else apply(message)
    },

    /** 換站別或離開頁面：之後的回應與訊息都不再更新畫面。 */
    dispose(): void {
      disposed = true
    },
  }
}
