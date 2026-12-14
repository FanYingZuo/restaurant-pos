import { shallowRef } from 'vue'
import { toFailure, type Failure } from '../../shared/ui/failure'
import type { Requester } from './admin'

export interface AuditLogEntry {
  id: number
  occurredAt: string
  businessDate: string
  /** 動作代碼，照後端原樣顯示。 */
  action: string
  targetType: string | null
  targetId: string | null
  beforeValue: string | null
  afterValue: string | null
  employeeId: number | null
  deviceId: number | null
  reason: string | null
}

export interface AuditLogPage {
  page: number
  size: number
  totalElements: number
  totalPages: number
  content: AuditLogEntry[]
}

/** 篩選條件；空白表示不篩選。 */
export interface AuditFilter {
  from: string
  to: string
  action: string
}

export const AUDIT_PAGE_SIZE = 20

export function auditPath(filter: AuditFilter, page: number): string {
  const params = new URLSearchParams()
  const filters = [
    ['from', filter.from],
    ['to', filter.to],
    ['action', filter.action],
  ] as const
  for (const [name, value] of filters) {
    if (value.trim()) params.set(name, value.trim())
  }
  params.set('page', String(page))
  params.set('size', String(AUDIT_PAGE_SIZE))
  return `/api/staff/audit-logs?${params}`
}

interface AuditState {
  busy: boolean
  page: AuditLogPage | null
  failure: Failure | null
}

export function createAuditFlow(requester: Requester) {
  const state = shallowRef<AuditState>({ busy: false, page: null, failure: null })
  let filter: AuditFilter = { from: '', to: '', action: '' }

  /** 失敗時清掉舊資料並回 null。 */
  async function fetchPage(page: number): Promise<AuditLogPage | null> {
    try {
      return await requester.request<AuditLogPage>('GET', auditPath(filter, page))
    } catch (error) {
      state.value = { busy: false, page: null, failure: toFailure(error) }
      return null
    }
  }

  async function run(work: () => Promise<AuditLogPage | null>): Promise<void> {
    if (state.value.busy) return
    state.value = { ...state.value, busy: true, failure: null }
    const page = await work()
    if (page) state.value = { busy: false, page, failure: null }
  }

  return {
    state,

    /** 依新的篩選條件查詢，直接顯示最後一頁：紀錄依編號遞增，最後一頁是最新的。 */
    loadLatest: (next: AuditFilter) =>
      run(async () => {
        filter = { ...next }
        const first = await fetchPage(0)
        if (!first || first.totalPages <= 1) return first
        return fetchPage(first.totalPages - 1)
      }),

    /** 換頁，沿用上一次的篩選條件。 */
    goTo: (page: number) => run(() => fetchPage(page)),
  }
}
