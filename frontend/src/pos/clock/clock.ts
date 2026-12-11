import { shallowRef } from 'vue'
import type { ApiClient } from '../../shared/api/client'
import { ApiError } from '../../shared/api/errors'
import { pinErrorMessage } from '../../shared/pin/pinInput'
import { toFailure, type Failure } from '../../shared/ui/failure'

export type ClockAction = 'CLOCK_IN' | 'CLOCK_OUT'
export type ShiftState = 'MISSING_CLOCK_IN' | 'MISSING_CLOCK_OUT' | 'ON_DUTY' | 'COMPLETE'

export interface ClockResult {
  employeeId: number
  employeeName: string
  state: ShiftState
  nextAction: ClockAction
  warnings: ('MISSING_CLOCK_IN' | 'MISSING_CLOCK_OUT')[]
  todayShifts: {
    shiftId: number
    clockInAt: string | null
    clockOutAt: string | null
    minutes: number | null
    state: ShiftState
    corrected: boolean
  }[]
  todayTotalMinutes: number
}

export const ACTION_LABELS: Record<ClockAction, string> = { CLOCK_IN: '上班', CLOCK_OUT: '下班' }

export const SHIFT_LABELS: Record<ShiftState, string> = {
  MISSING_CLOCK_IN: '上班未打卡',
  MISSING_CLOCK_OUT: '下班未打卡',
  ON_DUTY: '上班中',
  COMPLETE: '完整班次',
}

export const WARNING_LABELS: Record<ClockResult['warnings'][number], string> = {
  MISSING_CLOCK_IN: '沒打上班卡就下班：本次不計工時',
  MISSING_CLOCK_OUT: '前一營業日忘記打下班卡：該班不計工時',
}

const PATHS: Record<ClockAction, string> = {
  CLOCK_IN: '/api/staff/clock-in',
  CLOCK_OUT: '/api/staff/clock-out',
}

export function formatMinutes(minutes: number): string {
  return minutes < 60 ? `${minutes} 分` : `${Math.floor(minutes / 60)} 小時 ${minutes % 60} 分`
}

const timeFormat = new Intl.DateTimeFormat('en-GB', {
  timeZone: 'Asia/Taipei',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
})

/** 台北時間 HH:mm。 */
export function formatTime(iso: string | null): string {
  return iso === null ? '—' : timeFormat.format(new Date(iso))
}

interface ClockState {
  busy: boolean
  result: ClockResult | null
  /** 剛完成的打卡動作。 */
  done: ClockAction | null
  failure: Failure | null
}

const IDLE: ClockState = { busy: false, result: null, done: null, failure: null }

export function createClockFlow(client: ApiClient) {
  const state = shallowRef<ClockState>(IDLE)
  /** 機密：只在這次打卡流程的記憶體中，不放進畫面狀態。 */
  let pin: string | null = null

  async function send(path: string, using: string, done: ClockAction | null) {
    state.value = { ...state.value, busy: true, failure: null, done: null }
    try {
      const result = await client.request<ClockResult>('POST', path, { body: { pin: using } })
      pin = using
      state.value = { busy: false, result, done, failure: null }
    } catch (error) {
      const failure = toFailure(error)
      if (error instanceof ApiError) failure.message = pinErrorMessage(error)
      const pinRejected = error instanceof ApiError && (error.code === 'INVALID_PIN' || error.code === 'PIN_LOCKED')
      if (pinRejected) pin = null
      state.value = { busy: false, result: pinRejected ? null : state.value.result, done: null, failure }
    }
  }

  return {
    state,
    /** 查詢狀態，不打卡。 */
    async lookup(value: string): Promise<void> {
      if (!state.value.busy) await send('/api/staff/clock-status', value, null)
    },
    async punch(action: ClockAction): Promise<void> {
      if (!state.value.busy && pin !== null) await send(PATHS[action], pin, action)
    },
    reset(): void {
      pin = null
      state.value = IDLE
    },
  }
}
