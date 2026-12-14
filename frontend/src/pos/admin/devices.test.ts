import { describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../shared/api/errors'
import { countdownText, createDevicesFlow, deviceStatus, remainingSeconds, type Device } from './devices'

const device = (over: Partial<Device> = {}): Device => ({
  id: 3,
  name: '吧台 POS',
  deviceType: 'POS',
  createdAt: '2026-12-15T02:00:00Z',
  lastUsedAt: null,
  revokedAt: null,
  paired: false,
  ...over,
})

// 測試用的明顯假配對碼
const pairing = (over: Partial<Device> = {}) => ({
  device: device(over),
  pairingCode: 'TESTCODE',
  pairingExpiresAt: '2026-12-15T02:10:00Z',
})

describe('裝置狀態與倒數', () => {
  it('已撤銷、已配對、待配對', () => {
    expect(deviceStatus(device({ revokedAt: '2026-12-15T03:00:00Z', paired: true }))).toBe('已撤銷')
    expect(deviceStatus(device({ paired: true }))).toBe('已配對')
    expect(deviceStatus(device())).toBe('待配對')
  })

  it('剩餘秒數無條件進位，過期或時間不合法為 0', () => {
    const now = Date.parse('2026-12-15T02:00:00Z')
    expect(remainingSeconds('2026-12-15T02:10:00Z', now)).toBe(600)
    expect(remainingSeconds('2026-12-15T02:00:01.200Z', now)).toBe(2)
    expect(remainingSeconds('2026-12-15T01:59:59Z', now)).toBe(0)
    expect(remainingSeconds('not-a-time', now)).toBe(0)
  })

  it('倒數顯示 分:秒', () => {
    expect(countdownText(600)).toBe('10:00')
    expect(countdownText(59)).toBe('0:59')
    expect(countdownText(0)).toBe('0:00')
  })
})

describe('裝置管理流程', () => {
  const setup = (fail?: { path: string; code: string }) => {
    const request = vi.fn(async (method: string, path: string, _options?: unknown) => {
      if (fail && path === fail.path) throw new ApiError('server', fail.code, 403, 'trace-x')
      if (method === 'GET') return [device()]
      if (path.endsWith('/revoke')) return device({ revokedAt: '2026-12-15T03:00:00Z' })
      return pairing()
    })
    return { request, flow: createDevicesFlow({ request } as never) }
  }

  it('載入裝置列表', async () => {
    const { request, flow } = setup()
    await flow.load()
    expect(request).toHaveBeenCalledWith('GET', '/api/staff/devices')
    expect(flow.state.value.devices).toEqual([device()])
  })

  it('建立裝置後顯示配對碼與期限，並重新載入列表', async () => {
    const { request, flow } = setup()
    await expect(flow.create('吧台 POS', 'POS')).resolves.toBe('done')
    expect(request.mock.calls).toEqual([
      ['POST', '/api/staff/devices', { body: { name: '吧台 POS', deviceType: 'POS' } }],
      ['GET', '/api/staff/devices'],
    ])
    expect(flow.state.value.pairing).toEqual({
      deviceId: 3,
      deviceName: '吧台 POS',
      code: 'TESTCODE',
      expiresAt: '2026-12-15T02:10:00Z',
    })
  })

  it('重新產生配對碼', async () => {
    const { request, flow } = setup()
    await expect(flow.regenerate(3)).resolves.toBe('done')
    expect(request.mock.calls[0]).toEqual(['POST', '/api/staff/devices/3/pairing-code'])
    expect(flow.state.value.pairing?.deviceId).toBe(3)
  })

  it('關閉配對碼後不再保留', async () => {
    const { flow } = setup()
    await flow.create('吧台 POS', 'POS')
    flow.dismissPairing()
    expect(flow.state.value.pairing).toBeNull()
  })

  it('撤銷顯示中配對碼的裝置時一併丟棄配對碼；撤銷其他裝置則保留', async () => {
    const { request, flow } = setup()
    await flow.create('吧台 POS', 'POS')
    await expect(flow.revoke(9)).resolves.toBe('done')
    expect(flow.state.value.pairing?.deviceId).toBe(3)
    await expect(flow.revoke(3)).resolves.toBe('done')
    expect(request.mock.calls.at(-2)).toEqual(['POST', '/api/staff/devices/3/revoke'])
    expect(request.mock.calls.at(-1)).toEqual(['GET', '/api/staff/devices'])
    expect(flow.state.value.pairing).toBeNull()
  })

  it('撤銷自己被拒時顯示原因', async () => {
    const { flow } = setup({ path: '/api/staff/devices/3/revoke', code: 'DEVICE_SELF_REVOKE' })
    await expect(flow.revoke(3)).resolves.toBe('failed')
    expect(flow.state.value.failure).toEqual({ message: '不可撤銷目前使用中的裝置', requestId: 'trace-x' })
  })

  it('建立失敗時不顯示配對碼', async () => {
    const { flow } = setup({ path: '/api/staff/devices', code: 'VALIDATION_ERROR' })
    await expect(flow.create('x', 'KDS')).resolves.toBe('failed')
    expect(flow.state.value.pairing).toBeNull()
  })

  it('操作進行中再按一次回 busy，不送請求', async () => {
    let release: () => void = () => {}
    const request = vi.fn((method: string) =>
      method === 'GET'
        ? Promise.resolve([])
        : new Promise((resolve) => {
            release = () => resolve(pairing())
          }),
    )
    const flow = createDevicesFlow({ request } as never)
    const first = flow.create('吧台 POS', 'POS')
    await expect(flow.regenerate(3)).resolves.toBe('busy')
    expect(request).toHaveBeenCalledTimes(1)
    release()
    await expect(first).resolves.toBe('done')
  })
})
