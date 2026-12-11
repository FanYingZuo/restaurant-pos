import { shallowRef } from 'vue'
import type { ApiClient } from '../../shared/api/client'
import { ApiError } from '../../shared/api/errors'
import { createKeyKeeper } from '../../shared/api/requestKey'
import { toFailure, type Failure } from '../../shared/ui/failure'
import type { SessionSummary } from '../types'
import type { ItemInput, MenuCategory } from './selection'

export interface DraftItem {
  id: number
  menuItemId: number
  name: string
  unitPrice: number
  quantity: number
  lineTotal: number
  modifiers: { modifierId: number; name: string; priceDelta: number; quantity: number }[]
  note: string
}

interface Draft {
  items: DraftItem[]
}

/** 整個 App 共用：送出結果不明時離開點餐頁再回來，重送仍沿用同一個請求編號。 */
export const submitKeys = createKeyKeeper()

const MESSAGES: Record<string, string> = {
  MENU_ITEM_NOT_SELLABLE: '有品項已售完或下架，請移除後再試',
  CHECKOUT_IN_PROGRESS: '結帳中不能點餐',
}

export function orderBlockedReason(session: SessionSummary): string | null {
  if (session.status !== 'OPEN') return '用餐紀錄不在使用中，不能點餐'
  if (session.pendingRecheckout) return '此用餐紀錄待重新結帳，不能點餐'
  return session.checkoutInProgress ? '結帳中不能點餐' : null
}

interface OrderState {
  busy: boolean
  session: SessionSummary | null
  categories: MenuCategory[]
  items: DraftItem[]
  notice: string
  failure: Failure | null
}

export function createOrderFlow(client: ApiClient, sessionId: number, keys = submitKeys) {
  const state = shallowRef<OrderState>({
    busy: false,
    session: null,
    categories: [],
    items: [],
    notice: '',
    failure: null,
  })
  const update = (change: Partial<OrderState>) => (state.value = { ...state.value, ...change })
  const base = `/api/pos/sessions/${sessionId}`

  async function refresh() {
    const [menu, detail] = await Promise.all([
      client.request<{ categories: (MenuCategory & { active: boolean })[] }>('GET', '/api/pos/menu'),
      client.request<{ session: SessionSummary; draft: Draft | null }>('GET', base),
    ])
    update({
      categories: menu.categories.filter((c) => c.active),
      session: detail.session,
      items: detail.draft?.items ?? [],
    })
  }

  function failureOf(error: unknown): Failure {
    const failure = toFailure(error)
    if (error instanceof ApiError && error.code && Object.hasOwn(MESSAGES, error.code)) {
      failure.message = MESSAGES[error.code]
    }
    return failure
  }

  /** 一次只做一個操作；失敗時重新向伺服器取狀態，畫面上的草稿不自行清除。 */
  async function run(work: () => Promise<void>): Promise<boolean> {
    if (state.value.busy) return false
    update({ busy: true, failure: null, notice: '' })
    try {
      await work()
      return true
    } catch (error) {
      update({ failure: failureOf(error) })
      await refresh().catch(() => {})
      return false
    } finally {
      update({ busy: false })
    }
  }

  const changeDraft = (method: 'POST' | 'PUT' | 'DELETE', path: string, body?: ItemInput) =>
    run(async () => {
      const draft = await client.request<Draft>(method, `${base}/draft/items${path}`, { body })
      update({ items: draft.items })
    })

  return {
    state,

    async load(): Promise<void> {
      update({ busy: true, failure: null })
      try {
        await refresh()
      } catch (error) {
        update({ failure: failureOf(error) })
      } finally {
        update({ busy: false })
      }
    },

    add: (input: ItemInput) => changeDraft('POST', '', input),
    replace: (draftItemId: number, input: ItemInput) => changeDraft('PUT', `/${draftItemId}`, input),
    remove: (draftItemId: number) => changeDraft('DELETE', `/${draftItemId}`),

    submit: (note: string) =>
      run(async () => {
        const result = await keys.run(`submit-draft-${sessionId}`, (requestId) =>
          client.request<{ batchNo: number; itemCount: number; replayed: boolean }>('POST', `${base}/draft/submit`, {
            body: { requestId, note: note.trim() },
          }),
        )
        update({
          notice: result.replayed
            ? `先前那次已送出成功（第 ${result.batchNo} 批）。草稿若還有品項，請確認後再按送出`
            : `已送出第 ${result.batchNo} 批，共 ${result.itemCount} 項`,
        })
        // 已送出成功；重新載入失敗不當成送出失敗
        await refresh().catch((error) => update({ failure: failureOf(error) }))
      }),
  }
}
