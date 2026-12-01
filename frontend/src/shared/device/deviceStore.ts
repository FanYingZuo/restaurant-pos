export type DeviceAppName = 'pos' | 'kds'

export interface DeviceCredential {
  deviceId: number
  name: string
  /** 機密：只放在儲存空間與請求標頭，不顯示、不寫主控台。 */
  deviceToken: string
}

export type KeyValueStorage = Pick<Storage, 'getItem' | 'setItem' | 'removeItem'>

/** 憑證是網址安全 base64；其他字元放不進標頭，視為損壞。 */
const VALID_TOKEN = /^[A-Za-z0-9_-]+$/

export function toCredential(value: unknown): DeviceCredential | null {
  if (typeof value !== 'object' || value === null) return null
  const { deviceId, name, deviceToken } = value as Record<string, unknown>
  if (typeof deviceId !== 'number' || typeof name !== 'string') return null
  if (typeof deviceToken !== 'string' || !VALID_TOKEN.test(deviceToken)) return null
  return { deviceId, name, deviceToken }
}

/** POS 與廚房同來源、共用瀏覽器儲存空間，所以各用自己的鍵。 */
export function createDeviceStore(app: DeviceAppName, storage: KeyValueStorage) {
  const key = `restaurantpos.device.${app}`

  return {
    load(): DeviceCredential | null {
      try {
        return toCredential(JSON.parse(storage.getItem(key) ?? 'null'))
      } catch {
        return null
      }
    },
    save(credential: DeviceCredential): boolean {
      try {
        storage.setItem(key, JSON.stringify(credential))
        return true
      } catch {
        return false
      }
    },
    clear(): void {
      try {
        storage.removeItem(key)
      } catch {
        // 儲存空間無法使用時本來就沒有憑證
      }
    },
    isWritable(): boolean {
      const probe = `${key}.probe`
      try {
        storage.setItem(probe, '1')
        storage.removeItem(probe)
        return true
      } catch {
        return false
      }
    },
  }
}
