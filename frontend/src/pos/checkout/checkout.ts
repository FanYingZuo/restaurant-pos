import { shallowRef } from 'vue'
import type { ApiClient } from '../../shared/api/client'
import { ApiError } from '../../shared/api/errors'
import { createKeyKeeper, outcomeUnknown } from '../../shared/api/requestKey'
import { pinErrorMessage } from '../../shared/pin/pinInput'
import { toFailure, type Failure } from '../../shared/ui/failure'
import type { ActionOutcome, OrderItem } from '../sessions/detail'
import type { SessionSummary } from '../types'

export interface Payment {
  id: number
  methodCode: string
  receivedAmount: number
  appliedAmount: number
  changeAmount: number
  status: 'PENDING' | 'SUCCESS' | 'FAILED' | 'VOIDED' | 'REFUNDED'
}

export interface Checkout {
  id: number
  sessionId: number
  billNo: string
  status: 'IN_PROGRESS' | 'COMPLETED' | 'VOIDED' | 'ABANDONED'
  lines: {
    orderItemId: number
    name: string
    quantity: number
    lineTotal: number
    itemStatus: OrderItem['status']
    modifiers: { modifierId: number; name: string; quantity: number }[]
  }[]
  subtotal: number
  charges: { name: string; rate: number; amount: number }[]
  discount: number
  total: number
  paid: number
  change: number
  unpaid: number
  quickAmounts: number[]
  payments: Payment[]
}

export interface PaymentMethod {
  code: string
  name: string
  enabled: boolean
}

export const PAYMENT_STATUS_LABELS: Record<Payment['status'], string> = {
  PENDING: '待處理',
  SUCCESS: '成功',
  FAILED: '失敗',
  VOIDED: '已作廢',
  REFUNDED: '已退回',
}

/** 整個 App 共用：付款結果不明時離開頁面再回來，重送仍沿用同一個付款鍵。 */
export const paymentKeys = createKeyKeeper()

const MESSAGES: Record<string, string> = {
  UNSENT_ITEMS_EXIST: '草稿尚有品項，請先送出或清空',
  PAYMENT_IDEMPOTENCY_CONFLICT: '請先查看付款紀錄，再重新操作',
}

/** 正整數的實收金額；格式不合回 null。 */
export function parseAmount(raw: string): number | null {
  const text = raw.trim()
  const amount = /^[0-9]{1,9}$/.test(text) ? Number(text) : 0
  return amount > 0 ? amount : null
}

interface CheckoutState {
  busy: boolean
  session: SessionSummary | null
  bill: Checkout | null
  methods: PaymentMethod[]
  receipt: string
  notice: string
  failure: Failure | null
}

export function createCheckoutFlow(client: ApiClient, sessionId: number, keys = paymentKeys) {
  const state = shallowRef<CheckoutState>({
    busy: false,
    session: null,
    bill: null,
    methods: [],
    receipt: '',
    notice: '',
    failure: null,
  })
  const update = (change: Partial<CheckoutState>) => (state.value = { ...state.value, ...change })
  const sessionPath = `/api/pos/sessions/${sessionId}`
  const startPath = `${sessionPath}/checkout`

  async function loadSession(): Promise<SessionSummary> {
    const { session } = await client.request<{ session: SessionSummary }>('GET', sessionPath)
    update({ session })
    return session
  }

  /**
   * 向伺服器取目前狀態。「開始結帳」對結帳中的桌會回原帳單，但對未結帳的桌會建立新帳單，
   * 所以只在確定結帳中時呼叫。
   */
  async function refresh(): Promise<void> {
    const session = await loadSession()
    if (session.checkoutInProgress) {
      update({ bill: await client.request<Checkout>('POST', startPath) })
    }
  }

  async function loadReceipt(checkoutId: number) {
    const { text } = await client.request<{ text: string }>('GET', `/api/pos/checkouts/${checkoutId}/receipt`)
    update({ receipt: text })
  }

  function failureOf(error: unknown): Failure {
    const failure = toFailure(error)
    if (error instanceof ApiError) {
      failure.message = Object.hasOwn(MESSAGES, error.code ?? '') ? MESSAGES[error.code!] : pinErrorMessage(error)
    }
    return failure
  }

  async function act(
    work: () => Promise<void>,
    recover: (error: unknown) => Promise<void> = refresh,
  ): Promise<ActionOutcome> {
    if (state.value.busy) return 'busy'
    update({ busy: true, failure: null, notice: '' })
    try {
      await work()
      return 'done'
    } catch (error) {
      update({ failure: failureOf(error) })
      const code = error instanceof ApiError ? error.code : null
      if (code === 'INVALID_PIN' || code === 'PIN_LOCKED') return 'pin-rejected'
      await recover(error).catch(() => {})
      return 'failed'
    } finally {
      update({ busy: false })
    }
  }

  /**
   * 付款失敗後重新查詢。結果不明且已不在結帳中時保留畫面上的帳單，讓使用者重送確認
   * （沿用同一付款鍵）；被明確拒絕時清掉過期的帳單。
   */
  async function recoverPayment(error: unknown) {
    await refresh()
    if (state.value.session?.checkoutInProgress) return
    if (error instanceof ApiError && error.code === 'CHECKOUT_NOT_IN_PROGRESS') {
      update({ bill: null })
    } else if (outcomeUnknown(error)) {
      update({ notice: '帳單可能已結清。請以相同金額再按一次付款確認結果（不會重複收款）' })
    }
  }

  const checkoutPath = () => `/api/pos/checkouts/${state.value.bill!.id}`

  return {
    state,

    async load(): Promise<void> {
      update({ busy: true, failure: null })
      try {
        await refresh()
        const methods = await client.request<PaymentMethod[]>('GET', '/api/pos/payment-methods')
        update({ methods: methods.filter((m) => m.enabled) })
      } catch (error) {
        update({ failure: failureOf(error) })
      } finally {
        update({ busy: false })
      }
    },

    start: () =>
      act(async () => {
        update({ receipt: '', bill: await client.request<Checkout>('POST', startPath) })
        await loadSession()
      }),

    pay: (methodCode: string, receivedAmount: number) =>
      act(async () => {
        const current = state.value.bill!
        // 帳單多出付款紀錄代表上一筆結果已確定，換新鍵；否則重送沿用
        const operation = `pay-${current.id}-${current.payments.length}`
        const bill = await keys.run(operation, (paymentKey) =>
          client.request<Checkout>('POST', `${checkoutPath()}/payments`, {
            body: { paymentKey, methodCode, receivedAmount },
          }),
        )
        update({ bill })
        if (bill.status === 'COMPLETED') {
          update({ notice: '結帳完成' })
          // 款項已收；收據讀不到不算付款失敗
          await loadReceipt(bill.id).catch((error) => update({ failure: failureOf(error) }))
        }
      }, recoverPayment),

    showReceipt: () => act(() => loadReceipt(state.value.bill!.id)),

    refund: (paymentId: number, pin: string, reason: string) =>
      act(async () => {
        await client.request('POST', `${checkoutPath()}/payments/${paymentId}/refund`, {
          body: { pin, reason: reason.trim() },
        })
        update({ receipt: '', notice: '付款已退回' })
        await refresh()
      }),

    abandon: () =>
      act(async () => {
        await client.request('POST', `${checkoutPath()}/abandon`)
        update({ bill: null, receipt: '', notice: '已放棄結帳' })
        await loadSession()
      }),

    voidBill: (pin: string, reason: string) =>
      act(async () => {
        const bill = await client.request<Checkout>('POST', `${checkoutPath()}/void`, {
          body: { pin, reason: reason.trim() },
        })
        update({ bill, receipt: '', notice: '帳單已作廢，用餐紀錄已重新開啟' })
        await loadSession().catch((error) => update({ failure: failureOf(error) }))
      }),

    closeWithoutPayment: (pin: string, reason: string) =>
      act(async () => {
        await client.request('POST', `${sessionPath}/close-without-payment`, { body: { pin, reason: reason.trim() } })
      }),
  }
}
