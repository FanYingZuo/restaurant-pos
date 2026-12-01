import type { ApiClient } from '../api/client'
import { ApiError } from '../api/errors'
import { createDeviceStore, toCredential, type DeviceAppName, type KeyValueStorage } from './deviceStore'

export type PairingResult =
  | { ok: true; destination: '/pos/' | '/kds/' }
  | { ok: false; message: string; requestId: string | null }

const APPS: Record<string, DeviceAppName> = { POS: 'pos', KDS: 'kds' }

const RETRY_HINT = '請重試；如果重試顯示配對碼無效，請重新產生配對碼'

/** 去除前後空白並轉大寫；不是 8 位英數字回 null。 */
export function normalizePairingCode(raw: string): string | null {
  const code = raw.trim()
  return /^[A-Za-z0-9]{8}$/.test(code) ? code.toUpperCase() : null
}

function failureOf(error: unknown): PairingResult {
  if (!(error instanceof ApiError)) {
    return { ok: false, message: `配對失敗，${RETRY_HINT}`, requestId: null }
  }
  const { code, requestId } = error
  let message = error.message
  if (code === 'PAIRING_CODE_INVALID') message = '配對碼錯誤、已過期或已使用'
  else if (code === 'PAIRING_LOCKED') message = '嘗試次數過多，請 10 分鐘後再試'
  // 後端可能已經用掉配對碼
  else if (error.kind !== 'server' || code === 'INTERNAL_ERROR') message = `${error.message}。${RETRY_HINT}`
  return { ok: false, message, requestId }
}

export function createPairing({ client, storage }: { client: ApiClient; storage: KeyValueStorage }) {
  let busy = false
  const fail = (message: string): PairingResult => ({ ok: false, message, requestId: null })

  async function pair(pairingCode: string): Promise<PairingResult> {
    let response: Record<string, unknown> | null
    try {
      response = await client.request('POST', '/api/pairing', { body: { pairingCode } })
    } catch (error) {
      return failureOf(error)
    }
    const type = String(response?.deviceType)
    const credential = toCredential(response)
    if (!credential || !Object.hasOwn(APPS, type)) {
      return fail(`伺服器回應異常。${RETRY_HINT}`)
    }
    const app = APPS[type]
    if (!createDeviceStore(app, storage).save(credential)) {
      return fail('瀏覽器無法儲存裝置憑證。請開啟網站儲存空間後，重新產生配對碼')
    }
    return { ok: true, destination: `/${app}/` }
  }

  return {
    /** 送出中回 null（不重複送出）。 */
    async submit(raw: string): Promise<PairingResult | null> {
      if (busy) return null
      const code = normalizePairingCode(raw)
      if (!code) return fail('請輸入 8 位英數字配對碼')
      // 配對碼只能用一次，確定存得下才送出
      if (!createDeviceStore('pos', storage).isWritable()) {
        return fail('瀏覽器無法儲存資料，請開啟網站儲存空間後再配對')
      }
      busy = true
      try {
        return await pair(code)
      } finally {
        busy = false
      }
    },
  }
}
