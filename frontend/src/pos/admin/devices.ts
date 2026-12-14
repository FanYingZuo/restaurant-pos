import { shallowRef } from 'vue'
import { toFailure, type Failure } from '../../shared/ui/failure'
import type { AdminOutcome, Requester } from './admin'

export type DeviceType = 'POS' | 'KDS'
export const DEVICE_TYPES: DeviceType[] = ['POS', 'KDS']
export const DEVICE_TYPE_LABELS: Record<DeviceType, string> = { POS: 'POS 平板', KDS: '廚房 KDS' }

/** API 合約 Device：不含憑證與配對碼。 */
export interface Device {
  id: number
  name: string
  deviceType: DeviceType
  createdAt: string
  lastUsedAt: string | null
  revokedAt: string | null
  paired?: boolean
}

interface DevicePairing {
  device: Device
  pairingCode: string
  pairingExpiresAt: string
}

/** 畫面上顯示中的配對碼（機密）：只放記憶體，關閉、過期、撤銷或離開頁面即丟棄，不寫日誌、不存儲存空間。 */
export interface ShownPairing {
  deviceId: number
  deviceName: string
  code: string
  expiresAt: string
}

const DEVICES = '/api/staff/devices'

export function deviceStatus(device: Device): string {
  if (device.revokedAt) return '已撤銷'
  return device.paired ? '已配對' : '待配對'
}

/** 到期前剩幾秒（無條件進位）；已過期或時間不合法回 0。 */
export function remainingSeconds(expiresAt: string, nowMs: number): number {
  const end = Date.parse(expiresAt)
  return Number.isNaN(end) ? 0 : Math.max(0, Math.ceil((end - nowMs) / 1000))
}

export function countdownText(seconds: number): string {
  return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`
}

interface DevicesState {
  busy: boolean
  devices: Device[]
  pairing: ShownPairing | null
  failure: Failure | null
}

/** 裝置管理（P8-6），請求經由 DEVICE_MANAGE 解鎖。 */
export function createDevicesFlow(requester: Requester) {
  const state = shallowRef<DevicesState>({ busy: false, devices: [], pairing: null, failure: null })
  const update = (change: Partial<DevicesState>) => (state.value = { ...state.value, ...change })

  async function fetchDevices(): Promise<void> {
    try {
      update({ devices: await requester.request<Device[]>('GET', DEVICES) })
    } catch (error) {
      update({ failure: toFailure(error) })
    }
  }

  async function mutate<T>(send: () => Promise<T>, onDone: (result: T) => void): Promise<AdminOutcome> {
    if (state.value.busy) return 'busy'
    update({ busy: true, failure: null })
    let outcome: AdminOutcome = 'done'
    try {
      onDone(await send())
    } catch (error) {
      update({ failure: toFailure(error) })
      outcome = 'failed'
    }
    await fetchDevices()
    update({ busy: false })
    return outcome
  }

  const show = (result: DevicePairing) =>
    update({
      pairing: {
        deviceId: result.device.id,
        deviceName: result.device.name,
        code: result.pairingCode,
        expiresAt: result.pairingExpiresAt,
      },
    })

  return {
    state,
    clear: () => update({ failure: null }),

    async load(): Promise<void> {
      update({ failure: null })
      await fetchDevices()
    },

    create: (name: string, deviceType: DeviceType) =>
      mutate(() => requester.request<DevicePairing>('POST', DEVICES, { body: { name, deviceType } }), show),

    /** 舊配對碼立即失效；已配對的裝置用新碼配對後，原本的平板憑證會被取代。 */
    regenerate: (deviceId: number) =>
      mutate(() => requester.request<DevicePairing>('POST', `${DEVICES}/${deviceId}/pairing-code`), show),

    revoke: (deviceId: number) =>
      mutate(
        () => requester.request<Device>('POST', `${DEVICES}/${deviceId}/revoke`),
        () => {
          if (state.value.pairing?.deviceId === deviceId) update({ pairing: null })
        },
      ),

    dismissPairing: () => update({ pairing: null }),
  }
}
