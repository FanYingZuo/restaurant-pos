import type { ApiClient } from '../../shared/api/client'
import { ApiError } from '../../shared/api/errors'
import { toFailure, type Failure } from '../../shared/ui/failure'
import type { SessionSummary, TableView } from '../types'

const MIN_SCALE = 0.3
const MAX_SCALE = 3

export async function loadBoard(client: ApiClient) {
  const [tables, pending] = await Promise.all([
    client.request<TableView[]>('GET', '/api/pos/tables'),
    client.request<SessionSummary[]>('GET', '/api/pos/sessions/pending-recheckout'),
  ])
  return { tables, pending }
}

/** 使用中桌的小計（用餐紀錄編號 → 金額）；取不到的桌不列。 */
export async function loadSubtotals(client: ApiClient, tables: TableView[]) {
  const sessions = tables.flatMap((table) => (table.session ? [table.session.id] : []))
  const results = await Promise.allSettled(
    sessions.map((id) => client.request<{ subtotal: number }>('GET', `/api/pos/sessions/${id}`)),
  )
  const subtotals: Record<number, number> = {}
  results.forEach((result, i) => {
    if (result.status === 'fulfilled') subtotals[sessions[i]] = result.value.subtotal
  })
  return subtotals
}

export function boardSize(tables: TableView[]) {
  return {
    width: Math.max(0, ...tables.map((t) => t.x + t.width)),
    height: Math.max(0, ...tables.map((t) => t.y + t.height)),
  }
}

export const clampScale = (scale: number) => Math.min(MAX_SCALE, Math.max(MIN_SCALE, scale))

export function pinchScale(startScale: number, startDistance: number, distance: number): number {
  return startDistance > 0 ? clampScale((startScale * distance) / startDistance) : startScale
}

/** 版面比畫面寬時縮小到剛好放得下。 */
export function fitScale(viewWidth: number, contentWidth: number): number {
  return contentWidth > 0 ? clampScale(Math.min(1, viewWidth / contentWidth)) : 1
}

export function parseGuestCount(raw: string): number | null {
  const text = raw.trim()
  const count = /^[0-9]{1,2}$/.test(text) ? Number(text) : 0
  return count >= 1 ? count : null
}

export type OpenTableResult = { ok: true; sessionId: number } | { ok: false; failure: Failure; reload: boolean }

export async function openTable(client: ApiClient, tableId: number, guestCount: number): Promise<OpenTableResult> {
  try {
    const session = await client.request<SessionSummary>('POST', `/api/pos/tables/${tableId}/open`, {
      body: { guestCount },
    })
    return { ok: true, sessionId: session.id }
  } catch (error) {
    const failure = toFailure(error)
    const code = error instanceof ApiError ? error.code : null
    if (code === 'TABLE_OCCUPIED') failure.message = '此桌已被開啟'
    // 只有格式錯誤確定桌況沒變
    return { ok: false, failure, reload: code !== 'VALIDATION_ERROR' }
  }
}
