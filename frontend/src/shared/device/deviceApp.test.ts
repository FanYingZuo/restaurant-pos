import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createMemoryHistory } from 'vue-router'
import { checkConnection, createDeviceApp, type DeviceAppName } from './deviceApp'
import { createDeviceStore } from './deviceStore'
import { memoryStorage } from './testStorage'

const credential = { deviceId: 1, name: '測試裝置', deviceToken: 'test-token-device' }
const page = { render: () => null }

const errorResponse = (status: number, code: string) =>
  new Response(JSON.stringify({ code, message: 'x', timestamp: '2026-12-01T00:00:00Z' }), {
    status,
    headers: { 'X-Request-Id': 'trace-home' },
  })

function setup(app: DeviceAppName, paired: boolean, responder = () => new Response('[]')) {
  const storage = memoryStorage()
  if (paired) createDeviceStore(app, storage).save(credential)
  const fetch = vi.fn(async (_url: string, _init: RequestInit) => responder())
  const device = createDeviceApp(app, {
    storage,
    fetch,
    history: createMemoryHistory(),
    homePage: page,
    pairPage: page,
  })
  const go = async (path: string) => {
    await device.router.push(path)
    return device.router.currentRoute.value.path
  }
  return { device, fetch, storage, go }
}

beforeEach(() => {
  vi.spyOn(console, 'error').mockImplementation(() => {})
})

afterEach(() => vi.restoreAllMocks())

describe('頁面導向與憑證檢查', () => {
  it.each(['/', '/anything'])('G1 沒有憑證開 %s 導向配對頁', async (path) => {
    await expect(setup('pos', false).go(path)).resolves.toBe('/pair')
  })

  it('G1 另一個前端的憑證不算', async () => {
    const storage = memoryStorage()
    createDeviceStore('pos', storage).save(credential)
    const device = createDeviceApp('kds', {
      storage,
      history: createMemoryHistory(),
      homePage: page,
      pairPage: page,
    })
    await device.router.push('/')
    expect(device.router.currentRoute.value.path).toBe('/pair')
  })

  it('G2 已有憑證開配對頁導向首頁', async () => {
    const { go } = setup('pos', true)
    await expect(go('/pair')).resolves.toBe('/')
  })

  it('G2 已配對時不認得的路徑回首頁', async () => {
    await expect(setup('pos', true).go('/anything')).resolves.toBe('/')
  })

  it.each([
    ['pos', '/api/pos/payment-methods'],
    ['kds', '/api/kds/stations/K1/items'],
  ] as const)('%s 首頁用已存的憑證檢查連線', async (app, path) => {
    const { device, fetch } = setup(app, true)
    await expect(checkConnection(device)).resolves.toEqual({ ok: true })
    expect(fetch.mock.calls[0][0]).toBe(path)
    expect(new Headers(fetch.mock.calls[0][1].headers).get('X-Device-Token')).toBe(credential.deviceToken)
  })

  it('G3 DEVICE_TOKEN_INVALID 清除該前端憑證並回配對頁', async () => {
    const { device, storage, go } = setup('pos', true, () => errorResponse(401, 'DEVICE_TOKEN_INVALID'))
    createDeviceStore('kds', storage).save(credential)
    await go('/')
    await checkConnection(device)
    await vi.waitFor(() => expect(device.router.currentRoute.value.path).toBe('/pair'))
    expect(device.store.load()).toBeNull()
    expect(createDeviceStore('kds', storage).load()).toEqual(credential)
  })

  it.each([
    ['斷線', () => Promise.reject(new TypeError('offline')), /連線失敗/],
    ['類型不符', () => errorResponse(403, 'DEVICE_TYPE_FORBIDDEN'), /裝置類型/],
    ['伺服器錯誤', () => errorResponse(500, 'INTERNAL_ERROR'), /未預期/],
  ])('G4 %s 保留憑證並回傳錯誤與追蹤編號', async (_name, responder, message) => {
    const { device, go } = setup('pos', true, responder as () => Response)
    await go('/')
    const result = await checkConnection(device)
    expect(result.ok).toBe(false)
    if (!result.ok) {
      expect(result.message).toMatch(message)
      expect(result.requestId).toMatch(/^[A-Za-z0-9_-]{1,64}$/)
    }
    expect(device.store.load()).toEqual(credential)
    expect(device.router.currentRoute.value.path).toBe('/')
  })

  it('G4 手動重試成功', async () => {
    let attempts = 0
    const { device } = setup('pos', true, () => {
      if (++attempts === 1) throw new TypeError('offline')
      return new Response('[]')
    })
    await expect(checkConnection(device)).resolves.toMatchObject({ ok: false })
    await expect(checkConnection(device)).resolves.toEqual({ ok: true })
  })
})
