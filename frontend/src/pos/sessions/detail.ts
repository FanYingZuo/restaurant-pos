import { shallowRef } from 'vue'
import type { ApiClient, HttpMethod } from '../../shared/api/client'
import { toFailure, type Failure } from '../../shared/ui/failure'
import type { DraftItem } from '../ordering/orderFlow'
import type { ItemInput, MenuCategory } from '../ordering/selection'
import type { SessionSummary } from '../types'

export interface OrderItem extends DraftItem {
  status: 'PENDING' | 'IN_PROGRESS' | 'DONE' | 'CANCELLED'
  version: number
  cancelReason?: string | null
}

export interface Order {
  id: number
  batchNo: number
  status: 'SUBMITTED' | 'IN_PROGRESS' | 'PARTIALLY_SERVED' | 'SERVED' | 'CANCELLED'
  source: 'STAFF' | 'CUSTOMER'
  note: string
  version: number
  submittedAt: string
  items: OrderItem[]
}

export interface SessionDetail {
  session: SessionSummary
  draft: { items: DraftItem[] } | null
  orders: Order[]
  subtotal: number
}

export const ITEM_STATUS_LABELS: Record<OrderItem['status'], string> = {
  PENDING: '待處理',
  IN_PROGRESS: '製作中',
  DONE: '已完成',
  CANCELLED: '已取消',
}

export const ORDER_STATUS_LABELS: Record<Order['status'], string> = {
  SUBMITTED: '已送出',
  IN_PROGRESS: '製作中',
  PARTIALLY_SERVED: '部分上餐',
  SERVED: '已全部上餐',
  CANCELLED: '已取消',
}

export const SOURCE_LABELS: Record<Order['source'], string> = { STAFF: '服務員', CUSTOMER: '顧客' }

/** 取消品項、整單、開桌的理由選項（01-PLAN S5）；要增加選項改這裡。 */
export const CANCEL_REASONS = ['客人取消', '抱怨補償'] as const
export type CancelReason = (typeof CANCEL_REASONS)[number]

export const canChangeItem = (item: OrderItem) => item.status === 'PENDING' || item.status === 'IN_PROGRESS'

export const canCancelOrder = (order: Order) =>
  order.items.some((i) => i.status !== 'CANCELLED') && !order.items.some((i) => i.status === 'DONE')

export const canCancelSession = (orders: Order[]) =>
  orders.every((order) => order.items.every((i) => i.status === 'CANCELLED'))

/** 點餐、修改、取消、人數、服務費停用的原因；可操作回 null。 */
export function changeBlockedReason(session: SessionSummary): string | null {
  if (session.status !== 'OPEN') return '此用餐紀錄已不在使用中'
  if (session.pendingRecheckout) return '待重新結帳，只能進行結帳相關操作'
  return session.checkoutInProgress ? '結帳中，暫停點餐與修改' : null
}

/** done：成功；pin-rejected：PIN 沒過，可重新輸入；failed：其他錯誤（已重新載入）。 */
export type ActionOutcome = 'done' | 'pin-rejected' | 'failed' | 'busy'

interface DetailState {
  busy: boolean
  detail: SessionDetail | null
  categories: MenuCategory[]
  failure: Failure | null
}

export function createDetailFlow(client: ApiClient, sessionId: number) {
  const state = shallowRef<DetailState>({ busy: false, detail: null, categories: [], failure: null })
  const update = (change: Partial<DetailState>) => (state.value = { ...state.value, ...change })
  const sessionPath = `/api/pos/sessions/${sessionId}`

  async function refresh() {
    update({ detail: await client.request<SessionDetail>('GET', sessionPath) })
  }

  async function act(method: HttpMethod, path: string, body: unknown): Promise<ActionOutcome> {
    if (state.value.busy) return 'busy'
    update({ busy: true, failure: null })
    try {
      await client.request(method, path, { body })
    } catch (error) {
      update({ failure: toFailure(error) })
      await refresh().catch(() => {})
      update({ busy: false })
      return 'failed'
    }
    // 寫入已成功；重新載入失敗只提示，不當成操作失敗
    await refresh().catch((error) => update({ failure: toFailure(error) }))
    update({ busy: false })
    return 'done'
  }

  return {
    state,

    async load(): Promise<void> {
      update({ busy: true, failure: null })
      try {
        await refresh()
        // 菜單只用來修改品項；讀不到時明細仍可查看
        const menu = await client.request<{ categories: MenuCategory[] }>('GET', '/api/pos/menu')
        update({ categories: menu.categories })
      } catch (error) {
        update({ failure: toFailure(error) })
      } finally {
        update({ busy: false })
      }
    },

    modifyItem: (item: OrderItem, { quantity, modifiers, note }: ItemInput) =>
      act('PATCH', `/api/pos/order-items/${item.id}`, { expectedVersion: item.version, quantity, modifiers, note }),
    updateNote: (order: Order, note: string) =>
      act('PATCH', `/api/pos/orders/${order.id}/note`, { expectedVersion: order.version, note: note.trim() }),
    cancelItem: (itemId: number, reason: CancelReason) =>
      act('POST', `/api/pos/order-items/${itemId}/cancel`, { reason }),
    cancelOrder: (orderId: number, reason: CancelReason) => act('POST', `/api/pos/orders/${orderId}/cancel`, { reason }),
    /** 卡 16.3（待決 #36）：取消開桌不用理由。 */
    cancelSession: () => act('POST', `${sessionPath}/cancel`, {}),
    setGuestCount: (guestCount: number) => act('PATCH', `${sessionPath}/guest-count`, { guestCount }),
    setServiceCharge: (enabled: boolean) => act('PUT', `${sessionPath}/service-charge`, { enabled }),
  }
}
