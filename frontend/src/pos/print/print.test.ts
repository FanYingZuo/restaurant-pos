import { describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../shared/api/errors'
import {
  createPrintProblemsFlow,
  createReprinter,
  jobTime,
  problemText,
  relatedText,
  SOURCE_LABELS,
  STATUS_LABELS,
  targetLabel,
  TYPE_LABELS,
  type PrintJobSummary,
} from './print'

const job = (over: Partial<PrintJobSummary> = {}): PrintJobSummary => ({
  id: 7,
  type: 'KITCHEN',
  target: 'K1',
  status: 'FAILED',
  attempts: 5,
  nextAttemptAt: null,
  lastError: '印表機離線',
  source: 'EVENT',
  relatedId: 31,
  createdAt: '2026-12-15T06:05:00Z',
  printedAt: null,
  ...over,
})

describe('列印問題的顯示文字', () => {
  it('類型、狀態、來源與合約一致', () => {
    // 合約 1.7.0 加入換桌單 MOVE（卡 16.7）
    expect(TYPE_LABELS).toEqual({
      QR: 'QR 單',
      KITCHEN: '廚房單',
      MODIFY: '修改單',
      CANCEL: '取消單',
      RECEIPT: '收據',
      MOVE: '換桌單',
    })
    expect(STATUS_LABELS).toEqual({ PENDING: '待列印', PRINTED: '已列印', FAILED: '失敗' })
    expect(SOURCE_LABELS).toEqual({ EVENT: '業務事件', REPRINT: '手動重印' })
  })

  it('目標：站別原樣顯示，收據印表機顯示中文', () => {
    expect(targetLabel('K1')).toBe('K1')
    expect(targetLabel('RECEIPT')).toBe('收據印表機')
  })

  it('問題說明：失敗不再自動重試；等待過久仍會重試', () => {
    expect(problemText(job())).toBe('失敗：已試 5 次，不再自動重試')
    expect(problemText(job({ status: 'PENDING', attempts: 2 }))).toBe('等待列印超過 30 秒（已試 2 次，仍會自動重試）')
  })

  it('相關編號依類型說明', () => {
    expect(relatedText(job({ type: 'QR', relatedId: 12 }))).toBe('用餐紀錄 #12')
    expect(relatedText(job({ type: 'KITCHEN', relatedId: 31 }))).toBe('訂單 #31')
    expect(relatedText(job({ type: 'MODIFY', relatedId: 31 }))).toBe('訂單 #31')
    expect(relatedText(job({ type: 'CANCEL', relatedId: 31 }))).toBe('訂單 #31')
    expect(relatedText(job({ type: 'RECEIPT', relatedId: 5 }))).toBe('帳單 #5')
    expect(relatedText(job({ type: 'MOVE', relatedId: 12 }))).toBe('用餐紀錄 #12')
    expect(relatedText(job({ relatedId: null }))).toBe('')
  })

  it('時間以台北時間顯示月日與時分（失敗的工作可能是前幾天的）', () => {
    expect(jobTime('2026-12-15T06:05:00Z')).toBe('12/15 14:05')
    expect(jobTime('2026-12-15T17:30:00Z')).toBe('12/16 01:30')
    expect(jobTime(null)).toBe('—')
  })
})

describe('列印問題清單', () => {
  it('載入問題工作，保留伺服器的順序（舊的在上）', async () => {
    const request = vi.fn(async () => [job({ id: 3 }), job({ id: 9 })])
    const flow = createPrintProblemsFlow({ request } as never)
    await flow.load()
    expect(request).toHaveBeenCalledWith('GET', '/api/pos/print/problems')
    expect(flow.state.value.jobs.map((j) => j.id)).toEqual([3, 9])
  })

  it('重印建立新工作、標示這一列已重印，並重新載入', async () => {
    const request = vi.fn(async (method: string) => (method === 'POST' ? job({ id: 40, source: 'REPRINT' }) : [job()]))
    const flow = createPrintProblemsFlow({ request } as never)
    await flow.load()
    await flow.reprint(job())
    expect(request).toHaveBeenNthCalledWith(2, 'POST', '/api/pos/print/jobs/7/reprint')
    expect(request).toHaveBeenNthCalledWith(3, 'GET', '/api/pos/print/problems')
    expect(flow.state.value.reprinted).toEqual({ 7: 40 })
    expect(flow.state.value.notice).toBe('已重新排入列印：廚房單（新工作 #40）')
  })

  it('重印失敗時顯示原因並重新載入', async () => {
    const request = vi.fn(async (method: string) => {
      if (method === 'POST') throw new ApiError('server', 'PRINT_JOB_NOT_FOUND', 404, 'trace-p')
      return [job()]
    })
    const flow = createPrintProblemsFlow({ request } as never)
    await flow.reprint(job())
    expect(flow.state.value.failure?.requestId).toBe('trace-p')
    expect(flow.state.value.notice).toBe('')
    expect(request).toHaveBeenLastCalledWith('GET', '/api/pos/print/problems')
  })

  it('重印進行中再按不會重複建立', async () => {
    let finish: () => void = () => {}
    const request = vi.fn((method: string) =>
      method === 'POST' ? new Promise((resolve) => (finish = () => resolve(job({ id: 40 })))) : Promise.resolve([]),
    )
    const flow = createPrintProblemsFlow({ request } as never)
    const first = flow.reprint(job())
    await flow.reprint(job({ id: 8 }))
    finish()
    await first
    expect(request.mock.calls.filter(([method]) => method === 'POST')).toHaveLength(1)
  })
})

describe('重印 QR 與收據', () => {
  it.each([
    ['qr', 12, '/api/pos/sessions/12/reprint-qr', '已排入列印：QR 單（沒印出時請到「列印問題」查看）'],
    ['receipt', 5, '/api/pos/checkouts/5/reprint-receipt', '已排入列印：收據（沒印出時請到「列印問題」查看）'],
  ] as const)('%s', async (kind, id, path, notice) => {
    const request = vi.fn(async () => job({ id: 41, source: 'REPRINT' }))
    const reprinter = createReprinter({ request } as never)
    await reprinter.run(kind, id)
    expect(request).toHaveBeenCalledWith('POST', path)
    expect(reprinter.state.value).toMatchObject({ busy: false, notice, failure: null })
  })

  it('用餐已結束時顯示原因', async () => {
    const error = new ApiError('server', 'SESSION_NOT_OPEN', 409, 'trace-q')
    const reprinter = createReprinter({ request: vi.fn(async () => Promise.reject(error)) } as never)
    await reprinter.run('qr', 12)
    expect(reprinter.state.value.failure).toEqual({ message: error.message, requestId: 'trace-q' })
    expect(reprinter.state.value.notice).toBe('')
  })
})
