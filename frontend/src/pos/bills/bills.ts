import { shallowRef } from 'vue'
import { ApiError } from '../../shared/api/errors'
import { pinErrorMessage } from '../../shared/pin/pinInput'
import { toFailure, type Failure } from '../../shared/ui/failure'
import type { Requester } from '../admin/admin'
import type { Checkout } from '../checkout/checkout'
import type { ActionOutcome } from '../sessions/detail'

/** API 合約 CheckoutSummary（1.4.0，今日帳單的一筆）。 */
export interface CheckoutSummary {
  id: number
  sessionId: number
  tableNo: string
  billNo: string
  status: Checkout['status']
  total: number
  createdAt: string
  completedAt: string | null
  /** 已完成且為今天營業日（作廢仍需 PIN 與理由）。 */
  voidable: boolean
}

/** API 合約 CheckoutList。 */
export interface CheckoutList {
  businessDate: string
  checkouts: CheckoutSummary[]
}

export const CHECKOUT_STATUS_LABELS: Record<CheckoutSummary['status'], string> = {
  IN_PROGRESS: '結帳中',
  COMPLETED: '已完成',
  VOIDED: '已作廢',
  ABANDONED: '已放棄',
}

/** 沒選日期就不帶參數，由伺服器用今天營業日；有值原樣送出（格式由伺服器檢查）。 */
export function billsPath(date: string | null): string {
  const value = date?.trim() ?? ''
  return value ? `/api/pos/checkouts?businessDate=${encodeURIComponent(value)}` : '/api/pos/checkouts'
}

/** 新的帳單在上（伺服器依編號遞增）。 */
export const newestFirst = (rows: CheckoutSummary[]) => [...rows].sort((a, b) => b.id - a.id)

const timeFormat = new Intl.DateTimeFormat('en-GB', {
  timeZone: 'Asia/Taipei',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
})

/** 完成過的（已完成、已作廢）顯示完成時間，其餘顯示開始結帳時間；台北時間「時:分」。 */
export function billTime(bill: CheckoutSummary): string {
  return bill.completedAt !== null
    ? `完成 ${timeFormat.format(new Date(bill.completedAt))}`
    : `開始 ${timeFormat.format(new Date(bill.createdAt))}`
}

interface BillsState {
  loading: boolean
  list: CheckoutList | null
  /** 正在操作（收據、作廢）的帳單編號。 */
  busyId: number | null
  receipt: { id: number; text: string } | null
  notice: string
  /** 剛作廢的帳單：可回用餐詳情重新結帳。 */
  voided: { sessionId: number; billNo: string } | null
  failure: Failure | null
}

export function createBillsFlow(requester: Requester) {
  const state = shallowRef<BillsState>({
    loading: false,
    list: null,
    busyId: null,
    receipt: null,
    notice: '',
    voided: null,
    failure: null,
  })
  const update = (change: Partial<BillsState>) => (state.value = { ...state.value, ...change })
  /** 最近一次查詢的營業日（null 為今天），作廢後用同一個日期重新載入。 */
  let lastDate: string | null = null

  /** 操作之後重新載入；失敗時保留畫面上的清單與操作的結果，可按「重新整理」再試。 */
  async function reload(): Promise<void> {
    try {
      update({ list: await requester.request<CheckoutList>('GET', billsPath(lastDate)) })
    } catch {
      // 保留目前畫面
    }
  }

  return {
    state,

    /** 查詢指定營業日（null 為今天）；失敗時清掉舊清單，避免把上一次的結果當成這次的。 */
    async load(date: string | null): Promise<void> {
      lastDate = date
      update({ loading: true, failure: null, notice: '', voided: null, receipt: null })
      try {
        update({ list: await requester.request<CheckoutList>('GET', billsPath(date)) })
      } catch (error) {
        update({ list: null, failure: toFailure(error) })
      } finally {
        update({ loading: false })
      }
    },

    /** 顯示收據文字；再按同一張就收起。 */
    async showReceipt(bill: CheckoutSummary): Promise<void> {
      if (state.value.busyId !== null) return
      if (state.value.receipt?.id === bill.id) {
        update({ receipt: null })
        return
      }
      update({ busyId: bill.id, failure: null })
      try {
        const { text } = await requester.request<{ text: string }>('GET', `/api/pos/checkouts/${bill.id}/receipt`)
        update({ receipt: { id: bill.id, text } })
      } catch (error) {
        update({ failure: toFailure(error) })
      } finally {
        update({ busyId: null })
      }
    },

    /** 作廢（PIN＋理由）。PIN 錯誤或鎖定時保留對話框、不重新載入；其他結果都重新載入清單。 */
    async voidBill(bill: CheckoutSummary, pin: string, reason: string): Promise<ActionOutcome> {
      if (state.value.busyId !== null) return 'busy'
      update({ busyId: bill.id, failure: null, notice: '', voided: null })
      try {
        await requester.request('POST', `/api/pos/checkouts/${bill.id}/void`, { body: { pin, reason: reason.trim() } })
        update({
          receipt: null,
          notice: `帳單 #${bill.billNo}（${bill.tableNo}）已作廢，用餐紀錄已重新開啟`,
          voided: { sessionId: bill.sessionId, billNo: bill.billNo },
        })
        await reload()
        return 'done'
      } catch (error) {
        const failure = toFailure(error)
        if (error instanceof ApiError) failure.message = pinErrorMessage(error)
        update({ failure })
        const code = error instanceof ApiError ? error.code : null
        if (code === 'INVALID_PIN' || code === 'PIN_LOCKED') return 'pin-rejected'
        await reload()
        return 'failed'
      } finally {
        update({ busyId: null })
      }
    },
  }
}
