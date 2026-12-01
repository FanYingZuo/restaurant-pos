import { shallowRef } from 'vue'
import type { ApiClient, HttpMethod, RequestOptions, UnlockFunction } from '../api/client'
import { ApiError } from '../api/errors'

interface Held {
  function: UnlockFunction
  /** 機密：只在記憶體，不寫入任何儲存。 */
  token: string
}

/** 管理者解鎖：同時最多持有一個功能的憑證，離開管控頁面即釋放。 */
export function createUnlockSession(client: () => ApiClient) {
  const held = shallowRef<Held | null>(null)
  /** 每次釋放就遞增，讓釋放之後才回來的解鎖結果不被保留。 */
  let generation = 0

  function drop(): void {
    generation++
    held.value = null
  }

  function releaseHeld(token: Held): void {
    // 請求標頭在呼叫當下就組好，所以送出後可以立刻清掉
    const previous = held.value
    held.value = token
    // keepalive：關閉或重新整理分頁時仍會送出
    client()
      .request('DELETE', '/api/staff/unlock', { unlock: token.function, keepalive: true })
      .catch(() => {
        // 釋放失敗時後端會在閒置 30 分鐘後自行失效
      })
    held.value = previous
  }

  return {
    tokenFor: (fn: UnlockFunction): string | null => (held.value?.function === fn ? held.value.token : null),

    isUnlocked: (fn: UnlockFunction): boolean => held.value?.function === fn,

    current: (): UnlockFunction | null => held.value?.function ?? null,

    async unlock(fn: UnlockFunction, pin: string): Promise<void> {
      this.release()
      const startedAt = generation
      const { unlockToken } = await client().request<{ unlockToken: string }>('POST', '/api/staff/unlock', {
        body: { pin, function: fn },
      })
      const result = { function: fn, token: unlockToken }
      if (startedAt === generation) held.value = result
      else releaseHeld(result)
    },

    release(): void {
      const previous = held.value
      drop()
      if (previous) releaseHeld(previous)
    },

    /** 受管控的請求。回 FORBIDDEN 視為解鎖已失效。 */
    async request<T = void>(method: HttpMethod, path: string, options: RequestOptions = {}): Promise<T> {
      const using = held.value
      if (!using) throw new ApiError('server', 'FORBIDDEN', null, '')
      try {
        return await client().request<T>(method, path, { ...options, unlock: using.function })
      } catch (error) {
        if (error instanceof ApiError && error.code === 'FORBIDDEN' && held.value === using) drop()
        throw error
      }
    },
  }
}

export type UnlockSession = ReturnType<typeof createUnlockSession>
