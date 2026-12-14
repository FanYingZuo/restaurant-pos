import { shallowRef } from 'vue'
import { toFailure, type Failure } from '../../shared/ui/failure'
import type { ShiftRecord } from '../reports/reports'
import { isoToTaipeiInput, taipeiInputToIso, type AdminOutcome, type Requester } from './admin'

export interface ClockHistory {
  days: number
  fromBusinessDate: string
  toBusinessDate: string
  /** 新到舊。 */
  shifts: ShiftRecord[]
}

export interface HistoryQuery {
  /** null：所有員工。 */
  employeeId: number | null
  /** 以營業日計，含今天往前算，1～31。 */
  days: number
}

/** 更正既有班次：至少一個時間（UTC ISO）。 */
export interface ShiftTimes {
  clockInAt?: string
  clockOutAt?: string
}

export interface NewShift {
  employeeId: number
  clockInAt: string
  clockOutAt: string
}

/** 表單上兩個 datetime-local 輸入框的值（台北時間）。 */
export interface ShiftInputs {
  clockIn: string
  clockOut: string
}

export const HISTORY_DAYS = [2, 7, 14, 31] as const

const REASON_MAX_LENGTH = 255

export function clockHistoryPath(query: HistoryQuery): string {
  const params = new URLSearchParams()
  if (query.employeeId !== null) params.set('employeeId', String(query.employeeId))
  params.set('days', String(query.days))
  return `/api/staff/clock-history?${params}`
}

/**
 * 只回有改的時間。輸入空白表示不改（API 不能清掉已有的時間）；
 * 以分鐘比對，原本有秒數也不會誤判為修改。沒改或有欄位格式不對回 null。
 */
export function shiftChanges(
  shift: Pick<ShiftRecord, 'clockInAt' | 'clockOutAt'>,
  inputs: ShiftInputs,
): ShiftTimes | null {
  const changes: ShiftTimes = {}
  const fields = [
    ['clockInAt', inputs.clockIn, shift.clockInAt],
    ['clockOutAt', inputs.clockOut, shift.clockOutAt],
  ] as const
  for (const [field, raw, current] of fields) {
    const value = raw.trim()
    if (value === '' || value === isoToTaipeiInput(current)) continue
    const iso = taipeiInputToIso(value)
    if (iso === null) return null
    changes[field] = iso
  }
  return Object.keys(changes).length > 0 ? changes : null
}

interface ShiftsState {
  busy: boolean
  history: ClockHistory | null
  failure: Failure | null
}

export function createShiftsFlow(requester: Requester) {
  const state = shallowRef<ShiftsState>({ busy: false, history: null, failure: null })
  const update = (change: Partial<ShiftsState>) => (state.value = { ...state.value, ...change })
  let lastQuery: HistoryQuery | null = null

  async function fetchHistory(query: HistoryQuery): Promise<void> {
    lastQuery = query
    try {
      update({ history: await requester.request<ClockHistory>('GET', clockHistoryPath(query)) })
    } catch (error) {
      update({ history: null, failure: toFailure(error) })
    }
  }

  /** 理由必填；成功後用上一次的條件重新查詢。 */
  async function mutate(reason: string, send: (reason: string) => Promise<unknown>): Promise<AdminOutcome> {
    if (state.value.busy) return 'busy'
    const text = reason.trim()
    if (text.length === 0 || text.length > REASON_MAX_LENGTH) {
      update({
        failure: { message: text.length === 0 ? '請填寫更正理由' : '更正理由最多 255 字', requestId: '' },
      })
      return 'failed'
    }
    update({ busy: true, failure: null })
    try {
      await send(text)
    } catch (error) {
      update({ busy: false, failure: toFailure(error) })
      return 'failed'
    }
    if (lastQuery) await fetchHistory(lastQuery)
    update({ busy: false })
    return 'done'
  }

  return {
    state,
    clear: () => update({ failure: null }),

    async load(query: HistoryQuery): Promise<void> {
      if (state.value.busy) return
      update({ busy: true, failure: null })
      await fetchHistory(query)
      update({ busy: false })
    },

    correct: (shiftId: number, times: ShiftTimes, reason: string) =>
      mutate(reason, (text) =>
        requester.request<ShiftRecord>('PATCH', `/api/staff/shifts/${shiftId}`, { body: { ...times, reason: text } }),
      ),

    create: (shift: NewShift, reason: string) =>
      mutate(reason, (text) =>
        requester.request<ShiftRecord>('POST', '/api/staff/shifts', { body: { ...shift, reason: text } }),
      ),
  }
}
