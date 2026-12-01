import type { KeyValueStorage } from './deviceStore'

/** 測試用的記憶體儲存空間。 */
export function memoryStorage(): KeyValueStorage & { keys: () => string[] } {
  const values = new Map<string, string>()
  return {
    getItem: (key: string) => values.get(key) ?? null,
    setItem: (key: string, value: string) => void values.set(key, value),
    removeItem: (key: string) => void values.delete(key),
    keys: () => [...values.keys()],
  }
}

/** 模擬瀏覽器停用或寫滿儲存空間。 */
export function brokenStorage() {
  const fail = (): never => {
    throw new Error('storage unavailable')
  }
  return { getItem: fail, setItem: fail, removeItem: fail }
}
