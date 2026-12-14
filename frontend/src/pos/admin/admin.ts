import type { ApiClient } from '../../shared/api/client'

/**
 * 管理頁面送請求的對象：管控頁面傳入解鎖工作階段（自動帶解鎖憑證、FORBIDDEN 時上鎖），
 * 免解鎖的頁面（菜單管理）傳入一般用戶端；兩者的 request 介面相同。
 */
export type Requester = Pick<ApiClient, 'request'>

/** 管理操作的結果：完成、失敗（原因在 failure）、或上一個操作還在進行。 */
export type AdminOutcome = 'done' | 'failed' | 'busy'

const INPUT_PATTERN = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})(?::(\d{2}))?$/

const inputFormat = new Intl.DateTimeFormat('en-GB', {
  timeZone: 'Asia/Taipei',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
})

/** UTC 時間 → datetime-local 輸入框用的台北時間（yyyy-MM-ddTHH:mm）；沒有時間回空字串。 */
export function isoToTaipeiInput(iso: string | null): string {
  if (!iso) return ''
  const parts = Object.fromEntries(inputFormat.formatToParts(new Date(iso)).map((part) => [part.type, part.value]))
  return `${parts.year}-${parts.month}-${parts.day}T${parts.hour}:${parts.minute}`
}

/**
 * datetime-local 輸入框的台北時間 → UTC ISO；格式不合或日期不存在（例如 2 月 30 日）回 null。
 * 台灣沒有日光節約時間，固定 +08:00，不受平板本身的時區設定影響。
 */
export function taipeiInputToIso(value: string): string | null {
  const match = INPUT_PATTERN.exec(value.trim())
  if (!match) return null
  const [, year, month, day, hour, minute, second = '00'] = match
  const date = new Date(`${year}-${month}-${day}T${hour}:${minute}:${second}+08:00`)
  if (Number.isNaN(date.getTime())) return null
  if (isoToTaipeiInput(date.toISOString()) !== `${year}-${month}-${day}T${hour}:${minute}`) return null
  return date.toISOString()
}
