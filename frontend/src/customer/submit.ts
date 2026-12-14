import { shallowRef } from 'vue'
import type { ItemInput } from '../pos/ordering/selection'
import { ApiError } from '../shared/api/errors'
import { createKeyKeeper, outcomeUnknown } from '../shared/api/requestKey'
import { toFailure, type Failure } from '../shared/ui/failure'
import { customerFailure, type Requester } from './session'

/** API 合約 CustomerSubmitResult。 */
export interface CustomerSubmitResult {
  batchNo: number
  itemCount: number
  replayed: boolean
}

/** 結果不明的送單：只能用同一個請求編號、同樣內容重送（C1-3）。 */
export interface PendingOrder {
  items: ItemInput[]
  note: string
}

/** 送單被拒後要做的事：重新驗證用餐狀態、重新載入菜單、或連結已失效。 */
export type FollowUp = 'none' | 'session' | 'menu' | 'invalid'

const SESSION_CODES = new Set(['QR_EXPIRED', 'CHECKOUT_IN_PROGRESS', 'SESSION_NOT_OPEN', 'SESSION_PENDING_RECHECKOUT'])
const MENU_CODES = new Set([
  'MENU_ITEM_NOT_SELLABLE',
  'MENU_ITEM_NOT_FOUND',
  'INVALID_MODIFIER_SELECTION',
  'MODIFIER_GROUP_SELECTION_OUT_OF_RANGE',
  'MODIFIER_DUPLICATE_NOT_ALLOWED',
])

export function followUpFor(error: unknown): FollowUp {
  const code = error instanceof ApiError ? error.code : null
  if (code === null) return 'none'
  if (code === 'SESSION_TOKEN_INVALID') return 'invalid'
  if (SESSION_CODES.has(code)) return 'session'
  return MENU_CODES.has(code) ? 'menu' : 'none'
}

function submitFailure(error: unknown): Failure {
  if (outcomeUnknown(error)) {
    return {
      message: '無法確定是否已送出。請按「重新送出」：會用同一個請求編號重送，不會重複出單',
      requestId: toFailure(error).requestId,
    }
  }
  if (error instanceof ApiError && error.code === 'DUPLICATE_REQUEST') {
    return { message: '這次送單與先前的請求衝突，請再按一次「送出訂單」', requestId: error.requestId }
  }
  return customerFailure(error)
}

export const resultText = (result: CustomerSubmitResult) =>
  result.replayed
    ? `已確認送出第 ${result.batchNo} 批，共 ${result.itemCount} 項（先前那次已送達，沒有重複出單）`
    : `已送出第 ${result.batchNo} 批，共 ${result.itemCount} 項`

interface SubmitState {
  busy: boolean
  pending: PendingOrder | null
  failure: Failure | null
  result: CustomerSubmitResult | null
}

/**
 * 顧客送單。請求編號只在記憶體：結果不明時保留並鎖住內容，重送沿用；
 * 成功或被伺服器明確拒絕後，下一次用新的編號。
 */
export function createSubmitFlow(requester: Requester, sessionId: number, onRejected?: (error: unknown) => void) {
  const keys = createKeyKeeper()
  const state = shallowRef<SubmitState>({ busy: false, pending: null, failure: null, result: null })
  const update = (change: Partial<SubmitState>) => (state.value = { ...state.value, ...change })

  async function send(order: PendingOrder): Promise<CustomerSubmitResult | null> {
    update({ busy: true, failure: null, result: null })
    try {
      const result = await keys.run(`customer-order-${sessionId}`, (requestId) =>
        requester.request<CustomerSubmitResult>('POST', `/api/customer/sessions/${sessionId}/orders`, {
          body: { requestId, items: order.items, note: order.note },
        }),
      )
      update({ pending: null, result })
      return result
    } catch (error) {
      update({ pending: outcomeUnknown(error) ? order : null, failure: submitFailure(error) })
      onRejected?.(error)
      return null
    } finally {
      update({ busy: false })
    }
  }

  return {
    state,

    /** 送出購物車；送出中或有結果不明的送單時不動作。 */
    async submit(items: ItemInput[], note: string): Promise<CustomerSubmitResult | null> {
      if (state.value.busy || state.value.pending) return null
      return send({ items, note: note.trim() })
    },

    /** 用同一個請求編號、同樣內容重送結果不明的送單。 */
    async retry(): Promise<CustomerSubmitResult | null> {
      const pending = state.value.pending
      if (state.value.busy || !pending) return null
      return send(pending)
    },

    clearResult() {
      update({ result: null })
    },
  }
}
