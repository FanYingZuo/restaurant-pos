import { shallowRef } from 'vue'
import type { ApiClient } from '../shared/api/client'
import { ApiError } from '../shared/api/errors'
import { toFailure, type Failure } from '../shared/ui/failure'

export type Requester = Pick<ApiClient, 'request'>

/** API 合約 CustomerSession。 */
export interface CustomerSession {
  sessionId: number
  status: 'OPEN' | 'CLOSED' | 'CANCELLED'
  tableNo: string
  qrExpiresAt: string
  expired: boolean
  canOrder: boolean
  serviceChargeEnabled: boolean
}

/** 顧客看到的錯誤提示（C1-1、C1-3）；其他錯誤沿用共用訊息。 */
const CUSTOMER_MESSAGES: Record<string, string> = {
  SESSION_TOKEN_INVALID: '連結無效，請洽服務人員',
  QR_EXPIRED: 'QR 已過期，請洽服務人員',
  CHECKOUT_IN_PROGRESS: '正在結帳，無法再點餐',
  SESSION_NOT_OPEN: '用餐已結束',
  SESSION_PENDING_RECHECKOUT: '本桌目前無法點餐，請洽服務人員',
  CUSTOMER_ORDER_TOO_FAST: '送單太頻繁，請稍候再試',
  CUSTOMER_ORDER_LIMIT: '已達單次或本桌訂單數量上限，請洽服務人員',
  MENU_ITEM_NOT_SELLABLE: '部分品項已售完，請調整後再送',
}

export function customerFailure(error: unknown): Failure {
  const failure = toFailure(error)
  const code = error instanceof ApiError ? error.code : null
  return code !== null && CUSTOMER_MESSAGES[code] ? { ...failure, message: CUSTOMER_MESSAGES[code] } : failure
}

/** 不能點餐時的說明（C1-1）；可以點餐回 null。 */
export function sessionNotice(session: CustomerSession): string | null {
  if (session.status === 'CLOSED') return '用餐已結束，仍可查看本桌訂單'
  if (session.status === 'CANCELLED') return '本桌用餐已取消，請洽服務人員'
  if (session.expired) return 'QR 已過期：可查看本桌訂單，但不能再點餐；需要加點請洽服務人員'
  if (!session.canOrder) return '本桌正在結帳或暫停點餐，目前無法點餐，請洽服務人員'
  return null
}

interface SessionState {
  loading: boolean
  session: CustomerSession | null
  /** 連結無效（token 錯誤、用餐紀錄不存在）；之後不再能操作。 */
  invalid: boolean
  failure: Failure | null
}

export function createSessionFlow(requester: Requester, sessionId: number) {
  const state = shallowRef<SessionState>({ loading: false, session: null, invalid: false, failure: null })
  const update = (change: Partial<SessionState>) => (state.value = { ...state.value, ...change })

  return {
    state,

    async verify(): Promise<void> {
      update({ loading: true })
      try {
        const session = await requester.request<CustomerSession>('GET', `/api/customer/sessions/${sessionId}`)
        update({ session, invalid: false, failure: null })
      } catch (error) {
        const invalid = error instanceof ApiError && error.code === 'SESSION_TOKEN_INVALID'
        update({ failure: customerFailure(error), ...(invalid ? { invalid: true, session: null } : {}) })
      } finally {
        update({ loading: false })
      }
    },

    /** 送單或查詢被拒時，伺服器回的錯誤也可能表示連結失效。 */
    markInvalid(error: unknown): boolean {
      if (!(error instanceof ApiError) || error.code !== 'SESSION_TOKEN_INVALID') return false
      update({ invalid: true, session: null, failure: customerFailure(error) })
      return true
    },
  }
}
