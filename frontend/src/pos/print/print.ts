import { shallowRef } from 'vue'
import { toFailure, type Failure } from '../../shared/ui/failure'
import type { Requester } from '../admin/admin'

export type PrintJobType = 'QR' | 'KITCHEN' | 'MODIFY' | 'CANCEL' | 'RECEIPT' | 'MOVE'
export type PrintJobStatus = 'PENDING' | 'PRINTED' | 'FAILED'
export type PrintJobSource = 'EVENT' | 'REPRINT'

/** API 合約 PrintJobSummary：不含列印內容（內容含 QR 網址的 token）。 */
export interface PrintJobSummary {
  id: number
  type: PrintJobType
  target: string
  status: PrintJobStatus
  attempts: number
  nextAttemptAt: string | null
  lastError: string | null
  source: PrintJobSource
  relatedId: number | null
  createdAt: string
  printedAt: string | null
}

export const TYPE_LABELS: Record<PrintJobType, string> = {
  QR: 'QR 單',
  KITCHEN: '廚房單',
  MODIFY: '修改單',
  CANCEL: '取消單',
  RECEIPT: '收據',
  MOVE: '換桌單',
}

export const STATUS_LABELS: Record<PrintJobStatus, string> = { PENDING: '待列印', PRINTED: '已列印', FAILED: '失敗' }

export const SOURCE_LABELS: Record<PrintJobSource, string> = { EVENT: '業務事件', REPRINT: '手動重印' }

/** 目標是站別（K1、K2）或收據印表機（RECEIPT）。 */
export const targetLabel = (target: string) => (target === 'RECEIPT' ? '收據印表機' : target)

export function problemText(job: PrintJobSummary): string {
  return job.status === 'FAILED'
    ? `失敗：已試 ${job.attempts} 次，不再自動重試`
    : `等待列印超過 30 秒（已試 ${job.attempts} 次，仍會自動重試）`
}

/** 相關編號：QR 單與換桌單是用餐紀錄、廚房／修改／取消單是訂單、收據是帳單。 */
const RELATED_LABELS: Record<PrintJobType, string> = {
  QR: '用餐紀錄',
  KITCHEN: '訂單',
  MODIFY: '訂單',
  CANCEL: '訂單',
  RECEIPT: '帳單',
  MOVE: '用餐紀錄',
}

export const relatedText = (job: PrintJobSummary) =>
  job.relatedId === null ? '' : `${RELATED_LABELS[job.type]} #${job.relatedId}`

const dateTimeFormat = new Intl.DateTimeFormat('en-GB', {
  timeZone: 'Asia/Taipei',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
})

/** 台北時間「月/日 時:分」；失敗的工作會一直留在清單，可能是前幾天的。 */
export function jobTime(iso: string | null): string {
  const date = iso === null ? null : new Date(iso)
  if (date === null || Number.isNaN(date.getTime())) return '—'
  const parts = dateTimeFormat.formatToParts(date)
  const part = (type: Intl.DateTimeFormatPartTypes) => parts.find((p) => p.type === type)?.value ?? ''
  return `${part('month')}/${part('day')} ${part('hour')}:${part('minute')}`
}

interface ProblemsState {
  loading: boolean
  loaded: boolean
  jobs: PrintJobSummary[]
  /** 正在重印的工作編號。 */
  busyId: number | null
  notice: string
  failure: Failure | null
  /** 這次開啟頁面期間重印過的工作 → 新工作編號（原工作保留，仍會留在清單）。 */
  reprinted: Record<number, number>
}

export function createPrintProblemsFlow(requester: Requester) {
  const state = shallowRef<ProblemsState>({
    loading: false,
    loaded: false,
    jobs: [],
    busyId: null,
    notice: '',
    failure: null,
    reprinted: {},
  })
  const update = (change: Partial<ProblemsState>) => (state.value = { ...state.value, ...change })

  async function load(): Promise<void> {
    update({ loading: true })
    try {
      update({ jobs: await requester.request<PrintJobSummary[]>('GET', '/api/pos/print/problems'), loaded: true })
    } catch (error) {
      update({ failure: toFailure(error) })
    } finally {
      update({ loading: false })
    }
  }

  return {
    state,
    load,

    /** 手動重新整理：清掉上一次的提示。 */
    refresh(): Promise<void> {
      update({ notice: '', failure: null })
      return load()
    },

    /** 建立一筆內容相同的新工作；不論成功與否都重新載入。 */
    async reprint(job: PrintJobSummary): Promise<void> {
      if (state.value.busyId !== null) return
      update({ busyId: job.id, notice: '', failure: null })
      try {
        const created = await requester.request<PrintJobSummary>('POST', `/api/pos/print/jobs/${job.id}/reprint`)
        update({
          reprinted: { ...state.value.reprinted, [job.id]: created.id },
          notice: `已重新排入列印：${TYPE_LABELS[job.type]}（新工作 #${created.id}）`,
        })
      } catch (error) {
        update({ failure: toFailure(error) })
      } finally {
        update({ busyId: null })
      }
      await load()
    },
  }
}

interface ReprintState {
  busy: boolean
  notice: string
  failure: Failure | null
}

/** 重印 QR（不產生新 token）與重印收據。 */
export function createReprinter(requester: Requester) {
  const state = shallowRef<ReprintState>({ busy: false, notice: '', failure: null })

  return {
    state,
    async run(kind: 'qr' | 'receipt', id: number): Promise<void> {
      if (state.value.busy) return
      state.value = { busy: true, notice: '', failure: null }
      const path = kind === 'qr' ? `/api/pos/sessions/${id}/reprint-qr` : `/api/pos/checkouts/${id}/reprint-receipt`
      const name = kind === 'qr' ? TYPE_LABELS.QR : TYPE_LABELS.RECEIPT
      try {
        await requester.request<PrintJobSummary>('POST', path)
        state.value = { busy: false, notice: `已排入列印：${name}（沒印出時請到「列印問題」查看）`, failure: null }
      } catch (error) {
        state.value = { busy: false, notice: '', failure: toFailure(error) }
      }
    },
  }
}
