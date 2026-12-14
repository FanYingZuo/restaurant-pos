import type { InjectionKey } from 'vue'
import type { ApiClient } from '../shared/api/client'

/** 顧客頁共用：用餐紀錄編號與 API 用戶端（token 只在用戶端的閉包裡，不放進畫面狀態）。 */
export interface CustomerContext {
  sessionId: number | null
  hasToken: boolean
  client: ApiClient
}

export const CUSTOMER_APP: InjectionKey<CustomerContext> = Symbol('customerApp')
