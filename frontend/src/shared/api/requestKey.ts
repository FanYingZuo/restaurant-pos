import { ApiError, isErrorCode } from './errors'

/**
 * 32 字的隨機十六進位字串，用於冪等鍵與追蹤編號。
 * 用 getRandomValues：區域網路的一般 HTTP 網址上沒有 crypto.randomUUID。
 */
export function createRequestKey(): string {
  const bytes = crypto.getRandomValues(new Uint8Array(16))
  return Array.from(bytes, (byte) => byte.toString(16).padStart(2, '0')).join('')
}

/** 無法確定後端是否已處理時回 true；只有後端明確拒絕才回 false。 */
export function outcomeUnknown(error: unknown): boolean {
  if (!(error instanceof ApiError) || error.kind !== 'server' || error.code === null) {
    return true
  }
  return !isErrorCode(error.code) || error.code === 'INTERNAL_ERROR' || error.code === 'CONCURRENT_MODIFICATION'
}

/**
 * 管理冪等鍵（requestId、paymentKey）：結果不明時重送沿用同一個鍵；
 * 成功或被明確拒絕後，下一次用新鍵。鍵只存在記憶體。
 */
export function createKeyKeeper() {
  const keys = new Map<string, string>()

  return {
    async run<T>(operationId: string, send: (key: string) => Promise<T>): Promise<T> {
      const key = keys.get(operationId) ?? createRequestKey()
      keys.set(operationId, key)
      // 只清掉自己用的鍵，較早的請求晚回來時不影響後來的操作
      const release = () => {
        if (keys.get(operationId) === key) keys.delete(operationId)
      }
      try {
        const result = await send(key)
        release()
        return result
      } catch (error) {
        if (!outcomeUnknown(error)) release()
        throw error
      }
    },
  }
}
