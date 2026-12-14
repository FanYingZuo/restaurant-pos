import { shallowRef } from 'vue'
import type { Failure } from '../shared/ui/failure'
import { customerFailure, type Requester } from './session'

/** API 合約 ItemStatus：已完成與已取消是終點。 */
export type ItemStatus = 'PENDING' | 'IN_PROGRESS' | 'DONE' | 'CANCELLED'

export const ITEM_STATUS_LABELS: Record<ItemStatus, string> = {
  PENDING: '待處理',
  IN_PROGRESS: '製作中',
  DONE: '已完成',
  CANCELLED: '已取消',
}

/** API 合約 CustomerOrderItem：不含內部編號、版本、取消原因、價格。 */
export interface CustomerOrderItem {
  name: string
  quantity: number
  modifiers: { name: string; quantity: number }[]
  note: string
  status: ItemStatus
}

/** API 合約 CustomerOrder（含服務員送的單）。 */
export interface CustomerOrder {
  batchNo: number
  submittedAt: string
  note: string
  items: CustomerOrderItem[]
}

const timeFormat = new Intl.DateTimeFormat('en-GB', {
  timeZone: 'Asia/Taipei',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
})

export function orderTime(iso: string): string {
  const date = new Date(iso)
  return Number.isNaN(date.getTime()) ? '' : timeFormat.format(date)
}

export const modifierText = (modifiers: { name: string; quantity: number }[]) =>
  modifiers.map((m) => (m.quantity > 1 ? `${m.name}×${m.quantity}` : m.name)).join('、')

interface OrdersState {
  loading: boolean
  loaded: boolean
  orders: CustomerOrder[]
  failure: Failure | null
}

/**
 * 本桌所有正式單（同桌每支手機看到的都一樣）。顧客端不用 WebSocket：
 * 進入頁面、每次送單後與手動重新整理時載入；過期後仍可查看。
 */
export function createOrdersFlow(requester: Requester, sessionId: number, onRejected?: (error: unknown) => void) {
  const state = shallowRef<OrdersState>({ loading: false, loaded: false, orders: [], failure: null })
  const update = (change: Partial<OrdersState>) => (state.value = { ...state.value, ...change })
  let inFlight: Promise<void> | null = null
  let again = false

  async function run(): Promise<void> {
    update({ loading: true })
    try {
      do {
        again = false
        try {
          const data = await requester.request<{ orders: CustomerOrder[] }>(
            'GET',
            `/api/customer/sessions/${sessionId}/orders`,
          )
          update({ orders: [...data.orders].sort((a, b) => b.batchNo - a.batchNo), loaded: true, failure: null })
        } catch (error) {
          update({ failure: customerFailure(error) })
          onRejected?.(error)
        }
      } while (again)
    } finally {
      inFlight = null
      update({ loading: false })
    }
  }

  return {
    state,
    /** 載入中又被要求時，這次結束後再載入一次，不並行。 */
    load(): Promise<void> {
      if (inFlight) {
        again = true
        return inFlight
      }
      inFlight = run()
      return inFlight
    },
  }
}
