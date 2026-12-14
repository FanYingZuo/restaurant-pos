import { shallowRef } from 'vue'
import type { ApiClient } from '../../shared/api/client'
import { ApiError } from '../../shared/api/errors'
import { outcomeUnknown } from '../../shared/api/requestKey'
import { pinErrorMessage } from '../../shared/pin/pinInput'
import { toFailure, type Failure } from '../../shared/ui/failure'
import type { ShiftState } from '../clock/clock'
import type { ActionOutcome } from '../sessions/detail'

/** 報表與日結（卡 13.7）用到的回應型別，欄位以 API 合約為準。 */
export interface TodayOverview {
  businessDate: string
  revenue: number
  openTableCount: number
  onDutyCount: number
}

export interface RevenueRow {
  tableCount: number
  guestCount: number
  revenue: number
  subtotal: number
  serviceCharge: number
  voidCount: number
  abandonCount: number
  refundCount: number
  cancelledItemCount: number
}

export interface RevenueDay extends RevenueRow {
  businessDate: string
}

export interface RevenueReport {
  from: string
  to: string
  days: RevenueDay[]
  total: RevenueRow
}

export interface DayCloseInput {
  date: string
  reserveFund: number
  countedCash: number
}

export interface DayCloseView {
  businessDate: string
  reserveFund: number
  cashReceived: number
  expectedCash: number
  countedCash: number
  /** 實點−預期，可為負。 */
  difference: number
}

export interface DayCloseRecord extends DayCloseView {
  id: number
  closedAt: string
  employeeId: number
  employeeName: string
}

export type GroupBy = 'DAY' | 'WEEK' | 'MONTH'

export interface WorkHoursQuery {
  from: string
  to: string
  groupBy: GroupBy
  /** null：不篩選員工。 */
  employeeId: number | null
}

export interface WorkHoursRow {
  employeeId: number
  employeeName: string
  minutes: number
  shiftCount: number
  includesCorrected: boolean
}

export interface WorkHoursGroup {
  periodStart: string
  periodEnd: string
  rows: WorkHoursRow[]
}

export interface ShiftRecord {
  shiftId: number
  businessDate: string
  clockInAt: string | null
  clockOutAt: string | null
  minutes: number | null
  state: ShiftState
  corrected: boolean
  employeeId: number
  employeeName: string
}

export interface WorkHoursReport {
  groupBy: GroupBy
  groups: WorkHoursGroup[]
  anomalies: ShiftRecord[]
}

export interface EmployeeOption {
  id: number
  name: string
}

export const GROUP_LABELS: Record<GroupBy, string> = { DAY: '日', WEEK: '週', MONTH: '月' }

const withQuery = (path: string, params: Record<string, string | number>) =>
  `${path}?${new URLSearchParams(Object.entries(params).map(([name, value]) => [name, String(value)]))}`

export function revenuePath(from: string, to: string): string {
  return withQuery('/api/pos/reports/revenue', { from, to })
}

export function dayClosePreviewPath(input: DayCloseInput): string {
  return withQuery('/api/pos/reports/day-close/preview', {
    date: input.date,
    reserveFund: input.reserveFund,
    countedCash: input.countedCash,
  })
}

export function workHoursPath(query: WorkHoursQuery): string {
  const params: Record<string, string | number> = { from: query.from, to: query.to, groupBy: query.groupBy }
  if (query.employeeId !== null) params.employeeId = query.employeeId
  return withQuery('/api/pos/reports/work-hours', params)
}

/** 備用金與實點現金：0 以上、最多 9 位的整數；格式不合回 null。 */
export function parseCash(raw: string): number | null {
  const text = raw.trim()
  return /^[0-9]{1,9}$/.test(text) ? Number(text) : null
}

/** 日結差額（實點−預期）的說明文字。 */
export function differenceText(difference: number): string {
  if (difference > 0) return `多 ${difference}`
  if (difference < 0) return `短 ${-difference}`
  return '相符'
}

export function periodText(group: Pick<WorkHoursGroup, 'periodStart' | 'periodEnd'>): string {
  return group.periodStart === group.periodEnd ? group.periodStart : `${group.periodStart}～${group.periodEnd}`
}

const dateTimeFormat = new Intl.DateTimeFormat('en-GB', {
  timeZone: 'Asia/Taipei',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
})

/** 台北時間 yyyy-MM-dd HH:mm。 */
export function formatDateTime(iso: string): string {
  const parts = Object.fromEntries(dateTimeFormat.formatToParts(new Date(iso)).map((part) => [part.type, part.value]))
  return `${parts.year}-${parts.month}-${parts.day} ${parts.hour}:${parts.minute}`
}

/** 工時報表裡出現的員工（含異常清單），不重複、依第一次出現的順序。 */
export function employeeOptions(report: WorkHoursReport): EmployeeOption[] {
  const names = new Map<number, string>()
  const add = (id: number, name: string) => {
    if (!names.has(id)) names.set(id, name)
  }
  for (const group of report.groups) {
    for (const row of group.rows) add(row.employeeId, row.employeeName)
  }
  for (const shift of report.anomalies) add(shift.employeeId, shift.employeeName)
  return [...names].map(([id, name]) => ({ id, name }))
}

interface LoaderState<T> {
  busy: boolean
  data: T | null
  failure: Failure | null
}

/** 唯讀查詢。失敗時清掉舊資料，避免把上一次的結果當成這次的。 */
export function createLoader<T>(client: ApiClient) {
  const state = shallowRef<LoaderState<T>>({ busy: false, data: null, failure: null })

  return {
    state,
    async load(path: string): Promise<void> {
      if (state.value.busy) return
      state.value = { ...state.value, busy: true, failure: null }
      try {
        state.value = { busy: false, data: await client.request<T>('GET', path), failure: null }
      } catch (error) {
        state.value = { busy: false, data: null, failure: toFailure(error) }
      }
    },
  }
}

interface DayCloseState {
  busy: boolean
  /** 試算結果與當時的輸入；輸入改變後不能拿來存檔。 */
  preview: { input: DayCloseInput; view: DayCloseView } | null
  record: DayCloseRecord | null
  failure: Failure | null
}

const sameInput = (a: DayCloseInput, b: DayCloseInput) =>
  a.date === b.date && a.reserveFund === b.reserveFund && a.countedCash === b.countedCash

export function createDayCloseFlow(client: ApiClient) {
  const state = shallowRef<DayCloseState>({ busy: false, preview: null, record: null, failure: null })
  const update = (change: Partial<DayCloseState>) => (state.value = { ...state.value, ...change })

  /** 試算結果是否對應這組輸入；存檔前必須如此。 */
  function isCurrent(input: DayCloseInput | null): boolean {
    const preview = state.value.preview
    return input !== null && preview !== null && sameInput(preview.input, input)
  }

  return {
    state,
    isCurrent,

    async preview(input: DayCloseInput): Promise<void> {
      if (state.value.busy) return
      update({ busy: true, failure: null, record: null })
      try {
        const view = await client.request<DayCloseView>('GET', dayClosePreviewPath(input))
        update({ busy: false, preview: { input, view } })
      } catch (error) {
        update({ busy: false, preview: null, failure: toFailure(error) })
      }
    },

    /** PIN 只放進這次請求，不存進狀態。 */
    async save(input: DayCloseInput, pin: string): Promise<ActionOutcome> {
      if (state.value.busy) return 'busy'
      if (!isCurrent(input)) {
        update({ failure: { message: '輸入已變更，請重新試算', requestId: '' } })
        return 'failed'
      }
      update({ busy: true, failure: null })
      try {
        const record = await client.request<DayCloseRecord>('POST', '/api/pos/reports/day-close', {
          body: { date: input.date, reserveFund: input.reserveFund, countedCash: input.countedCash, pin },
        })
        update({ busy: false, preview: null, record })
        return 'done'
      } catch (error) {
        const failure = toFailure(error)
        if (error instanceof ApiError && (error.code === 'INVALID_PIN' || error.code === 'PIN_LOCKED')) {
          update({ busy: false, failure: { ...failure, message: pinErrorMessage(error) } })
          return 'pin-rejected'
        }
        // 同一天可存多筆、以最新為準，所以結果不明時重新試算後再存一次即可
        if (outcomeUnknown(error)) failure.message = '存檔結果不明，請重新試算後再存檔'
        update({ busy: false, preview: null, failure })
        return 'failed'
      }
    },
  }
}

interface WorkHoursState {
  busy: boolean
  report: WorkHoursReport | null
  /** 員工篩選的選項：取自最近一次未篩選的結果，篩選後保持不變。 */
  employees: EmployeeOption[]
  failure: Failure | null
}

export function createWorkHoursFlow(client: ApiClient) {
  const state = shallowRef<WorkHoursState>({ busy: false, report: null, employees: [], failure: null })

  return {
    state,
    async query(query: WorkHoursQuery): Promise<void> {
      if (state.value.busy) return
      state.value = { ...state.value, busy: true, failure: null }
      try {
        const report = await client.request<WorkHoursReport>('GET', workHoursPath(query))
        const employees = query.employeeId === null ? employeeOptions(report) : state.value.employees
        state.value = { busy: false, report, employees, failure: null }
      } catch (error) {
        state.value = { ...state.value, busy: false, report: null, failure: toFailure(error) }
      }
    },
  }
}
